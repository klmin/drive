package com.stowbase.content.docai.index;

import com.stowbase.content.docai.metrics.DocumentAiMetrics;
import com.stowbase.content.docai.model.DocumentIndexState;
import com.stowbase.content.docai.model.DocumentIndexStatus;
import com.stowbase.content.docai.repository.DocumentRepository;
import com.stowbase.content.docai.source.DocumentSource;
import com.stowbase.content.docai.source.DocumentSourceReader;
import com.stowbase.content.docai.tenant.DocumentAiTenantPolicy;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 색인기(extracted 토픽) — PG 청크 → 임베딩(배치) → OpenSearch bulk → 상태 INDEXED.
 * <ul>
 *   <li>멱등: 같은 내용·같은 색인 형식({@link #indexedAs})으로 이미 INDEXED 면 건너뛴다(reindex 요청 제외)</li>
 *   <li>Tika 를 다시 돌리지 않는다 — 임베딩 실패 재시도·모델 교체는 이 단계만 다시 투입</li>
 *   <li>쓰고 나서 확인(reconcile): 임베딩 동안 휴지통·이름 변경·이동이 반영됐을 수 있다. 쓴 뒤 PG 를 다시 읽어
 *       없어졌으면 지우고 메타가 바뀌었으면 고친다 — 메타 갱신기가 먼저 돌았어도 옛 값이 남지 않는다</li>
 * </ul>
 */
@Slf4j
@RequiredArgsConstructor
public class DocumentIndexingService {

    /**
     * 색인 문서 형식 판 — 색인에 쓰는 내용이 바뀌면 올린다. 색인 상태(embedding_model)에 모델과 함께 남아,
     * 판이 다른 파일은 백필 한 번으로 다시 색인된다(Tika 재실행 없음). 2 = 파일 대표 벡터(유사 문서)
     */
    static final int FORMAT = 2;

    private final DocumentSourceReader sourceReader;
    private final DocumentAiTenantPolicy tenantPolicy;
    private final DocumentRepository documentRepository;
    private final Embedder embedder;
    private final SearchIndex searchIndex;
    private final TransactionTemplate tx;
    private final int batchSize;
    private final DocumentAiMetrics metrics;

    /** @return 색인했으면 true */
    public boolean index(int userSeq, long resourceSeq, Instant sourceAt, boolean reindex) {
        DocumentIndexState state =
                documentRepository.findIndex(userSeq, resourceSeq).orElse(null);
        if (state == null || !state.status().hasChunks()) {
            return false;
        }
        if (state.status() == DocumentIndexStatus.INDEXED
                && !reindex
                && indexedAs().equals(state.embeddingModel())) {
            return false;
        }
        DocumentSource source = sourceReader.find(userSeq, resourceSeq).orElse(null);
        if (source == null || !source.isLiveFile() || !Objects.equals(source.storageKey(), state.contentKey())) {
            return false; // 휴지통·삭제·이동(다른 소유자)·새 내용 — 각각 해당 이벤트가 처리
        }
        if (!tenantPolicy.isEnabled(source.tenantSeq())) {
            return false; // 다른 기능(민감정보 탐지) 때문에 추출만 한 테넌트 — 본문을 임베딩 API 로 보내지 않는다. 상태는 EXTRACTED 로 남는다
        }

        var chunks = documentRepository.findChunks(userSeq, resourceSeq, state.versionNumber());
        long started = System.nanoTime();
        List<float[]> vectors = embed(chunks.stream().map(c -> c.content()).toList());
        metrics.embedded(Duration.ofNanos(System.nanoTime() - started));

        var indexed = new ArrayList<IndexedChunk>(chunks.size());
        for (int i = 0; i < chunks.size(); i++) {
            var c = chunks.get(i);
            indexed.add(new IndexedChunk(c.chunkNo(), c.content(), c.pageNo(), vectors.get(i)));
        }
        started = System.nanoTime();
        searchIndex.replaceDocument(
                IndexedFile.of(source, contentRev(state.contentKey())), FileVector.centroid(vectors), indexed);
        metrics.bulkIndexed(Duration.ofNanos(System.nanoTime() - started));

        Integer updated =
                tx.execute(s -> documentRepository.markIndexed(userSeq, resourceSeq, state.contentKey(), indexedAs()));
        reconcile(source, state.contentKey());
        if (updated != null && updated == 1 && sourceAt != null) {
            metrics.searchable(Duration.between(sourceAt, Instant.now()));
        }
        return true;
    }

    /** 색인 상태에 남기는 값 — 모델이나 형식 판이 바뀌면 다시 색인할 대상이 된다 */
    String indexedAs() {
        return embedder.modelName() + "#" + FORMAT;
    }

    private List<float[]> embed(List<String> texts) {
        List<float[]> vectors = new ArrayList<>(texts.size());
        for (int from = 0; from < texts.size(); from += batchSize) {
            vectors.addAll(embedder.embed(texts.subList(from, Math.min(texts.size(), from + batchSize))));
        }
        return vectors;
    }

    /** 쓴 뒤 PG 현재 상태와 맞춘다 */
    private void reconcile(DocumentSource written, String contentKey) {
        DocumentSource current =
                sourceReader.find(written.userSeq(), written.resourceSeq()).orElse(null);
        if (current == null || !current.isLiveFile()) {
            searchIndex.deleteResources(List.of(written.resourceSeq()));
        } else if (!sameMeta(written, current)) {
            searchIndex.updateFileMeta(IndexedFile.of(current, contentRev(contentKey)));
        }
    }

    private static boolean sameMeta(DocumentSource a, DocumentSource b) {
        return Objects.equals(a.name(), b.name())
                && a.ancestorSeqs().equals(b.ancestorSeqs())
                && a.userSeq() == b.userSeq();
    }

    /** 색인에 스토리지 key 를 그대로 두지 않는다 — 내용 구분용 짧은 해시 */
    public static String contentRev(String contentKey) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(contentKey.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest, 0, 12);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
