package com.thinkfree.drive.docai.assistant;

import com.thinkfree.drive.docai.config.DocumentAiProperty;
import com.thinkfree.drive.docai.exception.DocumentAiErrorCode;
import com.thinkfree.drive.docai.llm.LlmUsage;
import com.thinkfree.drive.docai.qa.DocumentAccessGuard;
import com.thinkfree.drive.docai.qa.DocumentQaService;
import com.thinkfree.drive.docai.qa.QaAnswer;
import com.thinkfree.drive.docai.qa.QaQuery;
import com.thinkfree.drive.docai.qa.QaSource;
import com.thinkfree.drive.docai.qa.QaStatus;
import com.thinkfree.drive.docai.qa.QaTurn;
import com.thinkfree.drive.global.exception.ApiRuntimeException;
import com.thinkfree.drive.partition.PartitionKey;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AssistantServiceTest {

    private static final int ME = 10;
    private static final int OWNER = 20;
    private static final int TENANT = 1;
    private static final Instant NOW = Instant.parse("2026-12-13T01:02:03.456789Z");
    private static final PartitionKey FOLDER = new PartitionKey(ME, 50);
    private static final PartitionKey SHARED_FILE = new PartitionKey(OWNER, 60);

    private final DocumentQaService qa = mock(DocumentQaService.class);
    private final AssistantConversationRepository repository = mock(AssistantConversationRepository.class);
    private final TransactionTemplate tx = mock(TransactionTemplate.class);
    private final Set<PartitionKey> viewable = new HashSet<>();
    private final DocumentAccessGuard guard = (user, keys) -> Set.copyOf(keys.stream().filter(viewable::contains).toList());
    private final AssistantService service = new AssistantService(qa, guard, repository, tx, property(Map.of("assistant.max-scope-resources", "2",
                                                                                                             "assistant.max-turns", "3",
                                                                                                             "qa.history-turns", "2")),
                                                                  Clock.fixed(NOW, ZoneOffset.UTC));

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        when(tx.execute(any())).thenAnswer(inv -> ((TransactionCallback<Object>) inv.getArgument(0)).doInTransaction(null));
        when(qa.validQuestion(any())).thenAnswer(inv -> ((String) inv.getArgument(0)).strip());
        when(qa.ask(eq(ME), eq(TENANT), any(QaQuery.class))).thenReturn(answered());
    }

    @Test
    void 범위를_정해_대화를_만들고_첫_턴을_한_번에_저장한다() {
        viewable.addAll(Set.of(FOLDER, SHARED_FILE));
        var items = List.of(new ScopeItem(ME, 50, "영업팀", true), new ScopeItem(OWNER, 60, "계약서.pdf", false));
        when(repository.findScopeItems(any())).thenReturn(items);
        when(repository.insertConversation(eq(ME), eq(TENANT), any(), eq(items), any())).thenReturn(7L);
        when(repository.insertTurn(eq(7L), any(), any(), any(), any(), any(), any(), any(), any())).thenReturn(70L);
        when(repository.find(7L, ME)).thenReturn(Optional.of(conversation(7, items, 1)));

        var started = service.start(ME, TENANT, "  이번 분기 영업 목표 알려줘  ", List.of(FOLDER, SHARED_FILE, FOLDER));

        ArgumentCaptor<QaQuery> query = ArgumentCaptor.forClass(QaQuery.class);
        verify(qa).ask(eq(ME), eq(TENANT), query.capture());
        assertThat(query.getValue().question()).isEqualTo("이번 분기 영업 목표 알려줘");
        assertThat(query.getValue().scope()).containsExactlyInAnyOrder(FOLDER, SHARED_FILE);
        assertThat(query.getValue().history()).isEmpty();
        verify(repository).insertConversation(ME, TENANT, "이번 분기 영업 목표 알려줘", items, Instant.parse("2026-12-13T01:02:03.456Z"));
        verify(repository).insertTurn(7L, "이번 분기 영업 목표 알려줘", "검색 질문", QaStatus.ANSWERED, "답 [1]", answered().sources(), "m", new LlmUsage(3, 2),
                                      Instant.parse("2026-12-13T01:02:03.456Z"));
        assertThat(started.scope()).allMatch(AssistantViews.ScopeView::available);
        assertThat(started.turn().turn().turnSeq()).isEqualTo(70L);
        assertThat(started.turn().sources()).singleElement().satisfies(s -> assertThat(s.available()).isTrue());
    }

    @Test
    void 범위에_볼_수_없는_리소스가_하나라도_있으면_403_LLM_을_부르지_않는다() {
        viewable.add(FOLDER);
        when(repository.findScopeItems(any())).thenReturn(List.of(new ScopeItem(ME, 50, "영업팀", true), new ScopeItem(OWNER, 60, "계약서.pdf", false)));

        assertThatThrownBy(() -> service.start(ME, TENANT, "질문", List.of(FOLDER, SHARED_FILE)))
                .isInstanceOf(ApiRuntimeException.class).hasFieldOrPropertyWithValue("code", DocumentAiErrorCode.SCOPE_FORBIDDEN);
        // 휴지통에 있어 리소스를 못 찾아도 같다
        viewable.add(SHARED_FILE);
        when(repository.findScopeItems(any())).thenReturn(List.of(new ScopeItem(ME, 50, "영업팀", true)));
        assertThatThrownBy(() -> service.start(ME, TENANT, "질문", List.of(FOLDER, SHARED_FILE)))
                .hasFieldOrPropertyWithValue("code", DocumentAiErrorCode.SCOPE_FORBIDDEN);
        assertThatThrownBy(() -> service.start(ME, TENANT, "질문", List.of(FOLDER, SHARED_FILE, new PartitionKey(ME, 70))))
                .hasFieldOrPropertyWithValue("code", DocumentAiErrorCode.SCOPE_TOO_LARGE);
        verify(qa, never()).ask(anyInt(), any(), any(QaQuery.class));
    }

    @Test
    void 이어_묻기는_대화_범위와_최근_턴을_넘긴다() {
        var items = List.of(new ScopeItem(ME, 50, "영업팀", true));
        when(repository.find(7L, ME)).thenReturn(Optional.of(conversation(7, items, 2)));
        when(repository.findRecentTurns(7L, 2)).thenReturn(List.of(turn(1, "A계약 알려줘", "공급 계약 [1]"), turn(2, "금액은?", null)));
        when(repository.insertTurn(anyLong(), any(), any(), any(), any(), any(), any(), any(), any())).thenReturn(71L);

        var view = service.reply(ME, TENANT, 7L, "그거 언제까지?");

        ArgumentCaptor<QaQuery> query = ArgumentCaptor.forClass(QaQuery.class);
        verify(qa).ask(eq(ME), eq(TENANT), query.capture());
        assertThat(query.getValue()).isEqualTo(new QaQuery("그거 언제까지?", List.of(FOLDER),
                                                           List.of(new QaTurn("A계약 알려줘", "공급 계약 [1]"), new QaTurn("금액은?", null))));
        assertThat(view.turn().turnSeq()).isEqualTo(71L);
        verify(qa).requireEnabled(TENANT);
    }

    @Test
    void 남의_대화는_404_턴_상한이면_409() {
        when(repository.find(8L, ME)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.reply(ME, TENANT, 8L, "q")).hasFieldOrPropertyWithValue("code", DocumentAiErrorCode.CONVERSATION_NOT_FOUND);
        assertThatThrownBy(() -> service.get(ME, 8L)).hasFieldOrPropertyWithValue("code", DocumentAiErrorCode.CONVERSATION_NOT_FOUND);
        assertThatThrownBy(() -> service.delete(ME, 8L)).hasFieldOrPropertyWithValue("code", DocumentAiErrorCode.CONVERSATION_NOT_FOUND);

        when(repository.find(7L, ME)).thenReturn(Optional.of(conversation(7, List.of(), 3)));
        assertThatThrownBy(() -> service.reply(ME, TENANT, 7L, "q")).hasFieldOrPropertyWithValue("code", DocumentAiErrorCode.CONVERSATION_FULL);
        verify(qa, never()).ask(anyInt(), any(), any(QaQuery.class));
    }

    @Test
    void 다시_열면_지금_볼_수_없는_범위와_출처를_표시하고_출처_이름과_앞부분을_감춘다() {
        var items = List.of(new ScopeItem(ME, 50, "영업팀", true), new ScopeItem(OWNER, 60, "계약서.pdf", false));
        when(repository.find(7L, ME)).thenReturn(Optional.of(conversation(7, items, 1)));
        var gone = new QaSource(2, OWNER, 60, "계약서.pdf", 1, "비밀 조항");
        when(repository.findTurns(7L)).thenReturn(List.of(new Turn(1, "q", "q", QaStatus.ANSWERED, "답 [1][2]",
                                                                  List.of(new QaSource(1, ME, 51, "목표.docx", null, "목표"), gone), "m", NOW)));
        viewable.addAll(Set.of(FOLDER, new PartitionKey(ME, 51)));   // 계약서 공유가 풀렸다

        var detail = service.get(ME, 7L);

        assertThat(detail.scope()).extracting(AssistantViews.ScopeView::available).containsExactly(true, false);
        assertThat(detail.turns().getFirst().sources()).extracting(AssistantViews.SourceView::name, AssistantViews.SourceView::snippet, AssistantViews.SourceView::available)
                                                       .containsExactly(tuple("목표.docx", "목표", true),
                                                                        tuple(null, null, false));
    }

    @Test
    void 제목은_첫_질문_앞부분() {
        assertThat(AssistantService.title(" 가\n나 ")).isEqualTo("가 나");
        assertThat(AssistantService.title("가".repeat(60))).isEqualTo("가".repeat(50) + "…");
    }

    private static QaAnswer answered() {
        return new QaAnswer(QaStatus.ANSWERED, "답 [1]", "m", List.of(new QaSource(1, ME, 51, "목표.docx", null, "목표")), "검색 질문", new LlmUsage(3, 2));
    }

    private static Conversation conversation(long seq, List<ScopeItem> scope, int turns) {
        return new Conversation(seq, ME, TENANT, "제목", scope, turns, NOW, NOW);
    }

    private static Turn turn(long seq, String question, String answer) {
        return new Turn(seq, question, question, answer == null ? QaStatus.NO_SOURCES : QaStatus.ANSWERED, answer, List.of(), "m", NOW);
    }

    private static DocumentAiProperty property(Map<String, String> values) {
        var source = new MapConfigurationPropertySource(values.entrySet().stream()
                                                              .collect(Collectors.toMap(e -> "drive.document." + e.getKey(), Map.Entry::getValue)));
        return new Binder(source).bindOrCreate("drive.document", Bindable.of(DocumentAiProperty.class));
    }
}
