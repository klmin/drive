package com.thinkfree.drive.docai.qa;

import com.thinkfree.drive.docai.config.DocumentAiProperty;
import com.thinkfree.drive.docai.exception.DocumentAiErrorCode;
import com.thinkfree.drive.docai.index.ChunkHit;
import com.thinkfree.drive.docai.index.Embedder;
import com.thinkfree.drive.docai.index.SearchIndex;
import com.thinkfree.drive.docai.index.SearchScope;
import com.thinkfree.drive.docai.repository.DocumentRepository;
import com.thinkfree.drive.docai.tenant.DocumentAiTenantPolicy;
import com.thinkfree.drive.global.exception.ApiRuntimeException;
import com.thinkfree.drive.partition.PartitionKey;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class DocumentQaServiceTest {

    private static final int ME = 10;
    private static final int OWNER = 20;
    private static final int TENANT = 1;

    private final DocumentRepository repository = mock(DocumentRepository.class);
    private final Embedder embedder = mock(Embedder.class);
    private final SearchIndex index = mock(SearchIndex.class);
    private final DocumentAiTenantPolicy tenantPolicy = mock(DocumentAiTenantPolicy.class);
    private final List<List<Evidence>> answered = new ArrayList<>();
    private Set<PartitionKey> viewable = Set.of();
    private DocumentAnswerer answerer = (question, evidences) -> {
        answered.add(evidences);
        return new AnswerResult("answer [1]", "test-model", 10, 5);
    };

    @BeforeEach
    void setUp() {
        when(tenantPolicy.isEnabled(TENANT)).thenReturn(true);
        when(repository.findSharedRoots(ME)).thenReturn(Set.of(100L));
        when(embedder.embed(any())).thenReturn(List.of(new float[]{1f, 0f}));
    }

    @Test
    void 색인_후보를_PG_권한으로_다시_거르고_근거_상한만큼만_쓴다() {
        when(index.matchChunks(eq("매출?"), any(), anyInt())).thenReturn(List.of(hit(ME, 1, 0), hit(OWNER, 2, 0), hit(ME, 1, 1)));
        when(index.nearestChunks(any(), any(), anyInt())).thenReturn(List.of(hit(OWNER, 3, 0), hit(ME, 1, 2)));
        viewable = Set.of(new PartitionKey(ME, 1), new PartitionKey(OWNER, 3));   // 2번은 그 사이 공유가 풀렸다

        QaAnswer answer = service(2).ask(ME, TENANT, "  매출?  ");

        assertThat(answer.status()).isEqualTo(QaStatus.ANSWERED);
        assertThat(answer.answer()).isEqualTo("answer [1]");
        assertThat(answer.sources()).extracting(QaSource::no).containsExactly(1, 2);
        assertThat(answer.sources()).extracting(QaSource::resourceSeq).doesNotContain(2L).hasSize(2);
        assertThat(answered.getFirst()).extracting(Evidence::no).containsExactly(1, 2);

        ArgumentCaptor<SearchScope> scope = ArgumentCaptor.forClass(SearchScope.class);
        org.mockito.Mockito.verify(index).matchChunks(anyString(), scope.capture(), anyInt());
        assertThat(scope.getValue()).isEqualTo(new SearchScope(TENANT, ME, Set.of(100L)));
    }

    @Test
    void 볼_수_있는_근거가_없으면_LLM_을_부르지_않는다() {
        when(index.matchChunks(anyString(), any(), anyInt())).thenReturn(List.of(hit(OWNER, 2, 0)));
        when(index.nearestChunks(any(), any(), anyInt())).thenReturn(List.of());

        QaAnswer answer = service(6).ask(ME, TENANT, "매출?");

        assertThat(answer).isEqualTo(QaAnswer.noSources());
        assertThat(answered).isEmpty();
    }

    @Test
    void 질문이_비었거나_길면_400_테넌트가_껐으면_403() {
        assertThatThrownBy(() -> service(6).ask(ME, TENANT, "  ")).isInstanceOf(ApiRuntimeException.class)
                                                                  .hasFieldOrPropertyWithValue("code", DocumentAiErrorCode.QUESTION_INVALID);
        assertThatThrownBy(() -> service(6).ask(ME, TENANT, "가".repeat(11))).hasFieldOrPropertyWithValue("code", DocumentAiErrorCode.QUESTION_INVALID);
        assertThatThrownBy(() -> service(6).ask(ME, 2, "매출?")).hasFieldOrPropertyWithValue("code", DocumentAiErrorCode.TENANT_DISABLED);
    }

    @Test
    void 답변_생성이_실패하면_502() {
        when(index.matchChunks(anyString(), any(), anyInt())).thenReturn(List.of(hit(ME, 1, 0)));
        when(index.nearestChunks(any(), any(), anyInt())).thenReturn(List.of());
        viewable = Set.of(new PartitionKey(ME, 1));
        answerer = (question, evidences) -> {
            throw new IllegalStateException("429");
        };

        assertThatThrownBy(() -> service(6).ask(ME, TENANT, "매출?")).hasFieldOrPropertyWithValue("code", DocumentAiErrorCode.ANSWER_FAILED);
    }

    private DocumentQaService service(int evidences) {
        DocumentAccessGuard guard = (requestUserSeq, keys) -> {
            assertThat(requestUserSeq).isEqualTo(ME);
            return Set.copyOf(keys.stream().filter(viewable::contains).toList());
        };
        return new DocumentQaService(repository, embedder, index, guard, (q, e) -> answerer.answer(q, e), tenantPolicy,
                                     new DocumentAiProperty.Qa(10, evidences, 10, 100));
    }

    private static ChunkHit hit(int owner, long resourceSeq, int chunkNo) {
        return new ChunkHit(owner, resourceSeq, "file" + resourceSeq + ".txt", chunkNo, null, "본문 " + resourceSeq + "-" + chunkNo, 1.0);
    }
}
