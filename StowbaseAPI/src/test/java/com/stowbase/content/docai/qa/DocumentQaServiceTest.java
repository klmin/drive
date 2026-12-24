package com.stowbase.content.docai.qa;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.stowbase.common.exception.ApiRuntimeException;
import com.stowbase.content.docai.config.DocumentAiProperty;
import com.stowbase.content.docai.exception.DocumentAiErrorCode;
import com.stowbase.content.docai.index.ChunkHit;
import com.stowbase.content.docai.index.Embedder;
import com.stowbase.content.docai.index.SearchIndex;
import com.stowbase.content.docai.index.SearchScope;
import com.stowbase.content.docai.llm.LlmUsage;
import com.stowbase.content.docai.repository.DocumentRepository;
import com.stowbase.content.docai.tenant.DocumentAiTenantPolicy;
import com.stowbase.drive.partition.PartitionKey;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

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
    private final List<List<QaTurn>> answeredHistory = new ArrayList<>();
    private final List<String> answeredQuestions = new ArrayList<>();
    private DocumentAnswerer answerer = (question, history, evidences) -> {
        answered.add(evidences);
        answeredHistory.add(history);
        answeredQuestions.add(question);
        return new AnswerResult("answer [1][2]", "test-model", new LlmUsage(10, 5));
    };
    private final List<List<QaTurn>> condensed = new ArrayList<>();
    private QuestionCondenser condenser = (question, history) -> {
        condensed.add(history);
        return new QuestionCondenser.Condensed("A계약 납기", new LlmUsage(3, 1));
    };

    @BeforeEach
    void setUp() {
        when(tenantPolicy.isEnabled(TENANT)).thenReturn(true);
        when(repository.findSharedRoots(ME)).thenReturn(Set.of(100L));
        when(embedder.embed(any())).thenReturn(List.of(new float[] {1f, 0f}));
    }

    @Test
    void 색인_후보를_PG_권한으로_다시_거르고_근거_상한만큼만_쓴다() {
        when(index.matchChunks(eq("매출?"), any(), anyInt(), anyInt()))
                .thenReturn(List.of(hit(ME, 1, 0), hit(OWNER, 2, 0), hit(ME, 1, 1)));
        when(index.nearestChunks(any(), any(), anyInt(), anyDouble()))
                .thenReturn(List.of(hit(OWNER, 3, 0), hit(ME, 1, 2)));
        viewable = Set.of(new PartitionKey(ME, 1), new PartitionKey(OWNER, 3)); // 2번은 그 사이 공유가 풀렸다

        QaAnswer answer = service(2).ask(ME, TENANT, "  매출?  ");

        assertThat(answer.status()).isEqualTo(QaStatus.ANSWERED);
        assertThat(answer.answer()).isEqualTo("answer [1][2]");
        assertThat(answer.sources()).extracting(QaSource::no).containsExactly(1, 2);
        assertThat(answer.sources())
                .extracting(QaSource::resourceSeq)
                .doesNotContain(2L)
                .hasSize(2);
        assertThat(answered.getFirst()).extracting(Evidence::no).containsExactly(1, 2);

        ArgumentCaptor<SearchScope> scope = ArgumentCaptor.forClass(SearchScope.class);
        verify(index).matchChunks(anyString(), scope.capture(), anyInt(), eq(60));
        assertThat(scope.getValue()).isEqualTo(new SearchScope(TENANT, ME, Set.of(100L)));
    }

    @Test
    void 한_파일은_청크_상한까지만_근거가_되어_다른_파일_자리를_남긴다() {
        // 같은 낱말이 반복되는 큰 파일(1번)이 두 검색 모두 상위를 차지해도, 키워드 1위인 5번이 근거에 들어와야 한다
        when(index.matchChunks(anyString(), any(), anyInt(), anyInt()))
                .thenReturn(List.of(hit(ME, 5, 0), hit(ME, 1, 0), hit(ME, 1, 1), hit(ME, 1, 2)));
        when(index.nearestChunks(any(), any(), anyInt(), anyDouble()))
                .thenReturn(List.of(hit(ME, 1, 0), hit(ME, 1, 1), hit(ME, 1, 2), hit(ME, 1, 3)));
        viewable = Set.of(new PartitionKey(ME, 1), new PartitionKey(ME, 5));

        service(6).ask(ME, TENANT, "매출?");

        assertThat(answered.getFirst())
                .extracting(Evidence::fileName)
                .containsExactlyInAnyOrder("file1.txt", "file1.txt", "file5.txt");
    }

    @Test
    void 키워드는_낱말_비율_벡터는_유사도_하한을_넘긴다() {
        when(index.matchChunks(anyString(), any(), anyInt(), anyInt())).thenReturn(List.of());
        when(index.nearestChunks(any(), any(), anyInt(), anyDouble())).thenReturn(List.of());

        assertThat(service(6).ask(ME, TENANT, "매출?").status()).isEqualTo(QaStatus.NO_SOURCES);
        verify(index).matchChunks(anyString(), any(), eq(10), eq(60));
        verify(index).nearestChunks(any(), any(), eq(10), eq(0.3));
        assertThat(answered).isEmpty();
    }

    @Test
    void 답변이_인용한_근거만_출처로_준다() {
        when(index.matchChunks(anyString(), any(), anyInt(), anyInt()))
                .thenReturn(List.of(hit(ME, 1, 0), hit(ME, 2, 0), hit(ME, 3, 0)));
        when(index.nearestChunks(any(), any(), anyInt(), anyDouble())).thenReturn(List.of());
        viewable = Set.of(new PartitionKey(ME, 1), new PartitionKey(ME, 2), new PartitionKey(ME, 3));
        answerer = (question, history, evidences) -> new AnswerResult("둘째 파일에 있습니다 [2].", "m", new LlmUsage(1, 1));

        assertThat(service(6).ask(ME, TENANT, "매출?").sources())
                .extracting(QaSource::no, QaSource::resourceSeq)
                .containsExactly(tuple(2, 2L));

        // '자료에 없음' 답변은 출처가 없다(답변 문장은 그대로 보여 준다)
        answerer = (question, history, evidences) -> new AnswerResult("제공된 자료에는 없습니다.", "m", new LlmUsage(1, 1));
        QaAnswer none = service(6).ask(ME, TENANT, "매출?");
        assertThat(none.answer()).isEqualTo("제공된 자료에는 없습니다.");
        assertThat(none.sources()).isEmpty();
    }

    @Test
    void 볼_수_있는_근거가_없으면_LLM_을_부르지_않는다() {
        when(index.matchChunks(anyString(), any(), anyInt(), anyInt())).thenReturn(List.of(hit(OWNER, 2, 0)));
        when(index.nearestChunks(any(), any(), anyInt(), anyDouble())).thenReturn(List.of());

        QaAnswer answer = service(6).ask(ME, TENANT, "매출?");

        assertThat(answer).isEqualTo(QaAnswer.noSources("매출?", LlmUsage.NONE));
        assertThat(answered).isEmpty();
    }

    @Test
    void 질문이_비었거나_길면_400_테넌트가_껐으면_403() {
        assertThatThrownBy(() -> service(6).ask(ME, TENANT, "  "))
                .isInstanceOf(ApiRuntimeException.class)
                .hasFieldOrPropertyWithValue("code", DocumentAiErrorCode.QUESTION_INVALID);
        assertThatThrownBy(() -> service(6).ask(ME, TENANT, "가".repeat(11)))
                .hasFieldOrPropertyWithValue("code", DocumentAiErrorCode.QUESTION_INVALID);
        assertThatThrownBy(() -> service(6).ask(ME, 2, "매출?"))
                .hasFieldOrPropertyWithValue("code", DocumentAiErrorCode.TENANT_DISABLED);
    }

    @Test
    void 답변_생성이_실패하면_502() {
        when(index.matchChunks(anyString(), any(), anyInt(), anyInt())).thenReturn(List.of(hit(ME, 1, 0)));
        when(index.nearestChunks(any(), any(), anyInt(), anyDouble())).thenReturn(List.of());
        viewable = Set.of(new PartitionKey(ME, 1));
        answerer = (question, history, evidences) -> {
            throw new IllegalStateException("429");
        };

        assertThatThrownBy(() -> service(6).ask(ME, TENANT, "매출?"))
                .hasFieldOrPropertyWithValue("code", DocumentAiErrorCode.ANSWER_FAILED);
    }

    @Test
    void 첫_질문은_재작성하지_않고_답변에_대화를_넘기지_않는다() {
        when(index.matchChunks(anyString(), any(), anyInt(), anyInt())).thenReturn(List.of(hit(ME, 1, 0)));
        when(index.nearestChunks(any(), any(), anyInt(), anyDouble())).thenReturn(List.of());
        viewable = Set.of(new PartitionKey(ME, 1));

        QaAnswer answer = service(6).ask(ME, TENANT, "매출?");

        assertThat(condensed).isEmpty();
        assertThat(answer.searchQuestion()).isEqualTo("매출?");
        assertThat(answer.usage()).isEqualTo(new LlmUsage(10, 5));
        assertThat(answeredHistory.getFirst()).isEmpty();
    }

    @Test
    void 후속_질문은_재작성한_질문으로_검색하고_답변에는_원문과_최근_대화를_넘긴다() {
        when(index.matchChunks(eq("A계약 납기"), any(), anyInt(), anyInt())).thenReturn(List.of(hit(ME, 1, 0)));
        when(index.nearestChunks(any(), any(), anyInt(), anyDouble())).thenReturn(List.of());
        viewable = Set.of(new PartitionKey(ME, 1));
        var history = List.of(
                new QaTurn("첫 질문", "오래된 답 [1]"),
                new QaTurn("A계약 알려줘", "A계약은 공급 계약입니다 [1][2]. 납기 조항이 있습니다."),
                new QaTurn("금액은?", null));

        QaAnswer answer = service(6).ask(ME, TENANT, new QaQuery("그거 언제까지?", List.of(), history));

        // 최근 2턴만, 앞선 답변은 인용 번호를 빼고 앞 12자만
        var recent = List.of(new QaTurn("A계약 알려줘", "A계약은 공급 계약입니…"), new QaTurn("금액은?", null));
        assertThat(condensed).containsExactly(recent);
        assertThat(answeredHistory).containsExactly(recent);
        assertThat(answeredQuestions).containsExactly("그거 언제까지?");
        assertThat(answer.searchQuestion()).isEqualTo("A계약 납기");
        assertThat(answer.usage()).isEqualTo(new LlmUsage(13, 6));
        verify(embedder).embed(List.of("A계약 납기"));
    }

    @Test
    void 재작성이_실패하면_원문으로_검색한다() {
        when(index.matchChunks(anyString(), any(), anyInt(), anyInt())).thenReturn(List.of());
        when(index.nearestChunks(any(), any(), anyInt(), anyDouble())).thenReturn(List.of());
        condenser = (question, history) -> {
            throw new IllegalStateException("timeout");
        };

        QaAnswer answer =
                service(6).ask(ME, TENANT, new QaQuery("그거 언제까지?", List.of(), List.of(new QaTurn("A계약", "답"))));

        assertThat(answer).isEqualTo(QaAnswer.noSources("그거 언제까지?", LlmUsage.NONE));
        verify(index).matchChunks(eq("그거 언제까지?"), any(), anyInt(), anyInt());
    }

    @Test
    void 범위는_지금_볼_수_있는_리소스로만_좁혀_검색한다() {
        when(index.matchChunks(anyString(), any(), anyInt(), anyInt())).thenReturn(List.of(hit(ME, 1, 0)));
        when(index.nearestChunks(any(), any(), anyInt(), anyDouble())).thenReturn(List.of());
        viewable = Set.of(new PartitionKey(ME, 50), new PartitionKey(ME, 1)); // (OWNER, 60) 은 그 사이 공유가 풀렸다

        service(6)
                .ask(
                        ME,
                        TENANT,
                        new QaQuery("매출?", List.of(new PartitionKey(ME, 50), new PartitionKey(OWNER, 60)), List.of()));

        ArgumentCaptor<SearchScope> scope = ArgumentCaptor.forClass(SearchScope.class);
        verify(index).matchChunks(anyString(), scope.capture(), anyInt(), anyInt());
        assertThat(scope.getValue()).isEqualTo(new SearchScope(TENANT, ME, Set.of(100L), Set.of(50L)));
    }

    @Test
    void 범위를_모두_볼_수_없게_되면_검색도_LLM_도_부르지_않는다() {
        QaAnswer answer = service(6)
                .ask(
                        ME,
                        TENANT,
                        new QaQuery("매출?", List.of(new PartitionKey(OWNER, 60)), List.of(new QaTurn("앞", "답"))));

        assertThat(answer).isEqualTo(QaAnswer.scopeUnavailable("매출?"));
        verifyNoInteractions(index, embedder);
        assertThat(condensed).isEmpty();
        assertThat(answered).isEmpty();
    }

    private DocumentQaService service(int evidences) {
        DocumentAccessGuard guard = (requestUserSeq, keys) -> {
            assertThat(requestUserSeq).isEqualTo(ME);
            return Set.copyOf(keys.stream().filter(viewable::contains).toList());
        };
        return new DocumentQaService(
                repository,
                embedder,
                index,
                guard,
                (q, h) -> condenser.condense(q, h),
                (q, h, e) -> answerer.answer(q, h, e),
                tenantPolicy,
                new DocumentAiProperty.Qa(10, evidences, 2, 0.3, 60, 10, 100, 2, 12, 50));
    }

    private static ChunkHit hit(int owner, long resourceSeq, int chunkNo) {
        return new ChunkHit(
                owner,
                resourceSeq,
                "file" + resourceSeq + ".txt",
                chunkNo,
                null,
                "본문 " + resourceSeq + "-" + chunkNo,
                1.0);
    }
}
