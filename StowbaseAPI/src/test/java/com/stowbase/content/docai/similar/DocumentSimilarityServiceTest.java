package com.stowbase.content.docai.similar;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.stowbase.content.docai.config.DocumentAiProperty;
import com.stowbase.content.docai.index.SearchIndex;
import com.stowbase.content.docai.index.SearchScope;
import com.stowbase.content.docai.index.SimilarFile;
import com.stowbase.content.docai.model.DocumentIndexState;
import com.stowbase.content.docai.model.DocumentIndexStatus;
import com.stowbase.content.docai.qa.DocumentAccessGuard;
import com.stowbase.content.docai.repository.DocumentRepository;
import com.stowbase.content.docai.source.DocumentSource;
import com.stowbase.content.docai.source.LiveFileFinder;
import com.stowbase.drive.partition.PartitionKey;
import com.stowbase.drive.resource.enums.ResourceType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class DocumentSimilarityServiceTest {

    private static final int ME = 10;
    private static final int OWNER = 20;
    private static final int TENANT = 1;
    private static final long FILE = 7;
    private static final String KEY = "storage-key";
    private static final float[] VECTOR = {1f, 0f};

    private final LiveFileFinder liveFileFinder = mock(LiveFileFinder.class);
    private final DocumentRepository repository = mock(DocumentRepository.class);
    private final SearchIndex index = mock(SearchIndex.class);
    private Set<PartitionKey> viewable = Set.of();
    private final DocumentAccessGuard accessGuard = (requestUserSeq, keys) -> viewable;
    private final DocumentSimilarityService service = new DocumentSimilarityService(
            liveFileFinder, repository, index, accessGuard, new DocumentAiProperty.Similar(2, 20, 0.5));

    @BeforeEach
    void setUp() {
        when(liveFileFinder.require(OWNER, FILE)).thenReturn(source());
        when(repository.findSharedRoots(ME)).thenReturn(Set.of(100L));
        indexState(DocumentIndexStatus.INDEXED);
        when(index.fileVector(FILE)).thenReturn(Optional.of(VECTOR));
    }

    @Test
    void 요청자_권한으로_찾고_PG_권한을_다시_거쳐_상위_size_만_준다() {
        when(index.nearestFiles(eq(VECTOR), any(), anyInt(), anyDouble(), anyLong()))
                .thenReturn(List.of(
                        similar(OWNER, 1, 0.9), similar(ME, 2, 0.8), similar(OWNER, 3, 0.7), similar(ME, 4, 0.6)));
        viewable =
                Set.of(new PartitionKey(OWNER, 1), new PartitionKey(OWNER, 3), new PartitionKey(ME, 4)); // 2번은 그 사이 휴지통

        SimilarView view = service.find(OWNER, FILE, ME);

        assertThat(view.status()).isEqualTo(SimilarStatus.READY);
        assertThat(view.files()).extracting(SimilarFile::resourceSeq).containsExactly(1L, 3L);
        // 기준 파일 소유자(OWNER)가 아니라 요청자(ME)의 범위로, 기준 파일은 빼고
        verify(index).nearestFiles(VECTOR, new SearchScope(TENANT, ME, Set.of(100L)), 20, 0.5, FILE);
    }

    @Test
    void 대표_벡터가_없으면_색인_전으로_알린다() {
        when(index.fileVector(FILE)).thenReturn(Optional.empty()); // 업로드 직후, 또는 유사 문서 도입 전 형식으로 색인됨

        assertThat(service.find(OWNER, FILE, ME)).isEqualTo(SimilarView.of(SimilarStatus.NOT_INDEXED));
        verify(index, never()).nearestFiles(any(), any(), anyInt(), anyDouble(), anyLong());
    }

    @Test
    void 본문을_꺼낼_수_없는_파일은_이유를_준다() {
        indexState(DocumentIndexStatus.UNSUPPORTED);

        assertThat(service.find(OWNER, FILE, ME).status()).isEqualTo(SimilarStatus.UNSUPPORTED);
        verify(index, never()).fileVector(anyLong());
    }

    private void indexState(DocumentIndexStatus status) {
        when(repository.findIndex(OWNER, FILE))
                .thenReturn(Optional.of(new DocumentIndexState(
                        OWNER,
                        FILE,
                        1,
                        KEY,
                        status,
                        10,
                        1,
                        false,
                        "model#2",
                        null,
                        1,
                        DocumentIndexState.TEXT_FORMAT,
                        List.of())));
    }

    private static DocumentSource source() {
        return new DocumentSource(
                OWNER,
                FILE,
                TENANT,
                ResourceType.FILE,
                "a.txt",
                "txt",
                "text/plain",
                10,
                KEY,
                1,
                false,
                List.of(),
                Instant.now());
    }

    private static SimilarFile similar(int owner, long resourceSeq, double similarity) {
        return new SimilarFile(owner, resourceSeq, "f" + resourceSeq + ".txt", similarity);
    }
}
