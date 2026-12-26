package com.stowbase.content.docai.label;

import com.stowbase.content.docai.extract.DocumentChunk;
import com.stowbase.content.docai.extract.TokenEstimator;
import com.stowbase.content.docai.model.DocumentIndexState;
import com.stowbase.content.docai.repository.DocumentRepository;
import com.stowbase.content.docai.source.DocumentSource;
import com.stowbase.content.docai.source.DocumentSourceReader;
import com.stowbase.content.docai.summary.DocumentSummaryService;
import com.stowbase.content.docai.tenant.DocumentAiTenantPolicy;
import com.stowbase.content.malware.guard.MalwareGuard;
import com.stowbase.drive.resource.insight.DocumentLabels;
import java.util.List;
import java.util.Objects;
import lombok.RequiredArgsConstructor;

/**
 * 추출이 끝난 문서에 분류를 붙인다 — PG 청크 앞부분 → LLM → tb_document_index.
 * <ul>
 *   <li>멱등: 이벤트가 아니라 PG 현재 상태로 판단한다. 지금 내용을 같은 판으로 이미 분류했으면 건너뛴다</li>
 *   <li>LLM 장애·잘못된 응답은 예외로 던져 컨슈머 재시도 → DLQ. 백필이 다시 분류한다</li>
 *   <li>분류하는 동안 내용이 바뀌면 저장하지 않는다(새 내용의 추출 이벤트가 온다)</li>
 * </ul>
 */
@RequiredArgsConstructor
public class DocumentLabelService {

    /** 종류와 주제는 앞부분이면 알 수 있다 — 긴 문서도 파일당 비용이 일정하다 */
    private static final int MAX_INPUT_TOKENS = 4_000;

    private final DocumentSourceReader sourceReader;
    private final DocumentAiTenantPolicy tenantPolicy;
    private final DocumentRepository documentRepository;
    private final DocumentLabelRepository labelRepository;
    private final MalwareGuard malwareGuard;
    private final DocumentClassifier classifier;

    /** @return 분류해 저장했으면 true */
    public boolean label(int userSeq, long resourceSeq) {
        DocumentIndexState state =
                documentRepository.findIndex(userSeq, resourceSeq).orElse(null);
        if (state == null || !state.status().hasChunks()) {
            return false;
        }
        DocumentSource source = sourceReader.find(userSeq, resourceSeq).orElse(null);
        if (source == null || !source.isLiveFile() || !Objects.equals(source.storageKey(), state.contentKey())) {
            return false;
        }
        if (!tenantPolicy.isEnabled(source.tenantSeq())
                || labelRepository.isLabelled(userSeq, resourceSeq, state.contentKey(), classifier.version())
                || malwareGuard.isInfected(state.contentKey())) {
            return false;
        }
        var chunks = documentRepository.findChunks(userSeq, resourceSeq, state.versionNumber());
        DocumentLabels labels = classifier.classify(source.name(), beginning(chunks));
        return labelRepository.save(
                userSeq, resourceSeq, state.contentKey(), state.textFormat(), labels, classifier.version());
    }

    /** 토큰 상한 안의 앞쪽 청크 — 첫 청크는 상한을 넘어도 넣는다(청크 크기 설정이 크면) */
    static String beginning(List<DocumentChunk> chunks) {
        var text = new StringBuilder();
        int tokens = 0;
        for (String part : DocumentSummaryService.withoutOverlap(chunks)) {
            tokens += TokenEstimator.estimate(part);
            if (!text.isEmpty() && tokens > MAX_INPUT_TOKENS) {
                break;
            }
            text.append(text.isEmpty() ? "" : "\n\n").append(part);
        }
        return text.toString();
    }
}
