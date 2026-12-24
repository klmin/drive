package com.stowbase.content.docai.similar;

import com.stowbase.content.docai.config.DocumentAiProperty;
import com.stowbase.content.docai.index.SearchIndex;
import com.stowbase.content.docai.index.SearchScope;
import com.stowbase.content.docai.index.SimilarFile;
import com.stowbase.content.docai.model.DocumentIndexState;
import com.stowbase.content.docai.qa.DocumentAccessGuard;
import com.stowbase.content.docai.repository.DocumentRepository;
import com.stowbase.content.docai.source.DocumentSource;
import com.stowbase.content.docai.source.LiveFileFinder;
import com.stowbase.drive.partition.PartitionKey;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import lombok.RequiredArgsConstructor;

/**
 * 유사 문서 — 파일 대표 벡터(청크 평균)가 가까운 파일을 요청자가 볼 수 있는 문서 안에서 찾는다.
 * <pre>
 * 기준 파일 대표 벡터(색인) → kNN(FILE 문서, 권한 필터, 자기 제외, 유사도 하한) → PG 권한 재확인 → 상위 size
 * </pre>
 * 외부 AI 호출이 없다 — 벡터는 색인할 때 이미 만들었다.
 */
@RequiredArgsConstructor
public class DocumentSimilarityService {

    private final LiveFileFinder liveFileFinder;
    private final DocumentRepository documentRepository;
    private final SearchIndex searchIndex;
    private final DocumentAccessGuard accessGuard;
    private final DocumentAiProperty.Similar property;

    /**
     * @param userSeq        파일이 있는 드라이브 소유자(공유받은 파일이면 공유한 사람) — 보기 권한은 컨트롤러가 확인했다
     * @param requestUserSeq 요청자 — 결과는 이 사람이 볼 수 있는 파일만
     */
    public SimilarView find(int userSeq, long resourceSeq, int requestUserSeq) {
        DocumentSource source = liveFileFinder.require(userSeq, resourceSeq);
        Optional<DocumentIndexState> state =
                documentRepository.findIndex(userSeq, resourceSeq).filter(s -> s.processed(source.storageKey()));
        Optional<SimilarStatus> unavailable = state.flatMap(DocumentSimilarityService::unavailable);
        if (unavailable.isPresent()) {
            return SimilarView.of(unavailable.get());
        }
        // 색인 전이거나, 유사 문서 도입 전 형식으로 색인돼 대표 벡터가 없다
        Optional<float[]> vector = searchIndex.fileVector(resourceSeq);
        if (vector.isEmpty()) {
            return SimilarView.of(SimilarStatus.NOT_INDEXED);
        }

        var scope =
                new SearchScope(source.tenantSeq(), requestUserSeq, documentRepository.findSharedRoots(requestUserSeq));
        List<SimilarFile> candidates = searchIndex.nearestFiles(
                vector.get(), scope, property.candidates(), property.minSimilarity(), resourceSeq);
        Set<PartitionKey> viewable = accessGuard.viewable(
                requestUserSeq,
                candidates.stream().map(DocumentSimilarityService::key).toList());
        return new SimilarView(
                SimilarStatus.READY,
                candidates.stream()
                        .filter(f -> viewable.contains(key(f)))
                        .limit(property.size())
                        .toList());
    }

    private static Optional<SimilarStatus> unavailable(DocumentIndexState state) {
        return switch (state.status()) {
            case UNSUPPORTED -> Optional.of(SimilarStatus.UNSUPPORTED);
            case TOO_LARGE -> Optional.of(SimilarStatus.TOO_LARGE);
            case FAILED -> Optional.of(SimilarStatus.EXTRACTION_FAILED);
            case PENDING, EXTRACTED, INDEXED -> Optional.empty();
        };
    }

    private static PartitionKey key(SimilarFile file) {
        return new PartitionKey(file.driveUserSeq(), file.resourceSeq());
    }
}
