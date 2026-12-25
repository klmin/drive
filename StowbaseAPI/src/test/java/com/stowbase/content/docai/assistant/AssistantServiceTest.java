package com.stowbase.content.docai.assistant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.stowbase.common.exception.ApiRuntimeException;
import com.stowbase.common.search.enums.SortOrder;
import com.stowbase.content.docai.assistant.route.AssistantRouter;
import com.stowbase.content.docai.assistant.route.Route;
import com.stowbase.content.docai.assistant.search.AssistantUserDirectory;
import com.stowbase.content.docai.assistant.search.CriteriaResolver;
import com.stowbase.content.docai.assistant.search.FileHit;
import com.stowbase.content.docai.assistant.search.FileSearchCriteria;
import com.stowbase.content.docai.assistant.search.FileSearchCriteria.Owner;
import com.stowbase.content.docai.assistant.search.FileSearchPort;
import com.stowbase.content.docai.assistant.search.Period;
import com.stowbase.content.docai.assistant.search.SearchFilesArgs;
import com.stowbase.content.docai.config.DocumentAiProperty;
import com.stowbase.content.docai.exception.DocumentAiErrorCode;
import com.stowbase.content.docai.llm.LlmUsage;
import com.stowbase.content.docai.qa.DocumentAccessGuard;
import com.stowbase.content.docai.qa.DocumentQaService;
import com.stowbase.content.docai.qa.QaAnswer;
import com.stowbase.content.docai.qa.QaQuery;
import com.stowbase.content.docai.qa.QaSource;
import com.stowbase.content.docai.qa.QaStatus;
import com.stowbase.content.docai.qa.QaTurn;
import com.stowbase.drive.partition.PartitionKey;
import com.stowbase.drive.resource.enums.FileType;
import com.stowbase.drive.resource.enums.ResourceSortField;
import com.stowbase.drive.resource.enums.ResourceType;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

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
    private final DocumentAccessGuard guard =
            (user, keys) -> Set.copyOf(keys.stream().filter(viewable::contains).toList());
    private final AssistantUserDirectory directory = mock(AssistantUserDirectory.class);
    private final FileSearchPort fileSearch = mock(FileSearchPort.class);
    private Route route = new Route.Ask("독립 질문", new LlmUsage(5, 1), "router");
    private final List<String> routed = new ArrayList<>();
    private final AssistantRouter router = (question, history) -> {
        routed.add(question);
        if (route == null) {
            throw new IllegalStateException("router down");
        }
        return route;
    };
    private final AssistantService service = service(false);
    private final AssistantService searching = service(true);

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        when(tx.execute(any()))
                .thenAnswer(inv -> ((TransactionCallback<Object>) inv.getArgument(0)).doInTransaction(null));
        when(qa.validQuestion(any())).thenAnswer(inv -> ((String) inv.getArgument(0)).strip());
        when(qa.ask(eq(ME), eq(TENANT), any(QaQuery.class))).thenReturn(answered());
    }

    @Test
    void 범위를_정해_대화를_만들고_첫_턴을_한_번에_저장한다() {
        viewable.addAll(Set.of(FOLDER, SHARED_FILE));
        var items = List.of(new ScopeItem(ME, 50, "영업팀", true), new ScopeItem(OWNER, 60, "계약서.pdf", false));
        when(repository.findScopeItems(any())).thenReturn(items);
        when(repository.insertConversation(eq(ME), eq(TENANT), any(), eq(items), any()))
                .thenReturn(7L);
        when(repository.insertTurn(eq(7L), any(), any()))
                .thenAnswer(inv -> inv.<Turn>getArgument(1).withSeq(70L));
        when(repository.find(7L, ME)).thenReturn(Optional.of(conversation(7, items, 1)));

        var started = service.start(ME, TENANT, "  이번 분기 영업 목표 알려줘  ", null, List.of(FOLDER, SHARED_FILE, FOLDER));

        ArgumentCaptor<QaQuery> query = ArgumentCaptor.forClass(QaQuery.class);
        verify(qa).ask(eq(ME), eq(TENANT), query.capture());
        assertThat(query.getValue().question()).isEqualTo("이번 분기 영업 목표 알려줘");
        assertThat(query.getValue().scope()).containsExactlyInAnyOrder(FOLDER, SHARED_FILE);
        assertThat(query.getValue().history()).isEmpty();
        verify(repository)
                .insertConversation(ME, TENANT, "이번 분기 영업 목표 알려줘", items, Instant.parse("2026-12-13T01:02:03.456Z"));
        verify(repository)
                .insertTurn(
                        7L,
                        new Turn(
                                0,
                                "이번 분기 영업 목표 알려줘",
                                "검색 질문",
                                QaStatus.ANSWERED,
                                "답 [1]",
                                answered().sources(),
                                "m",
                                null,
                                List.of(),
                                Instant.parse("2026-12-13T01:02:03.456Z")),
                        new LlmUsage(3, 2));
        assertThat(routed).isEmpty(); // 자연어 검색이 꺼져 있으면 라우터를 부르지 않는다
        assertThat(started.scope()).allMatch(AssistantViews.ScopeView::available);
        assertThat(started.turn().turn().turnSeq()).isEqualTo(70L);
        assertThat(started.turn().sources())
                .singleElement()
                .satisfies(s -> assertThat(s.available()).isTrue());
    }

    @Test
    void 범위에_볼_수_없는_리소스가_하나라도_있으면_403_LLM_을_부르지_않는다() {
        viewable.add(FOLDER);
        when(repository.findScopeItems(any()))
                .thenReturn(List.of(new ScopeItem(ME, 50, "영업팀", true), new ScopeItem(OWNER, 60, "계약서.pdf", false)));

        assertThatThrownBy(() -> service.start(ME, TENANT, "질문", null, List.of(FOLDER, SHARED_FILE)))
                .isInstanceOf(ApiRuntimeException.class)
                .hasFieldOrPropertyWithValue("code", DocumentAiErrorCode.SCOPE_FORBIDDEN);
        // 휴지통에 있어 리소스를 못 찾아도 같다
        viewable.add(SHARED_FILE);
        when(repository.findScopeItems(any())).thenReturn(List.of(new ScopeItem(ME, 50, "영업팀", true)));
        assertThatThrownBy(() -> service.start(ME, TENANT, "질문", null, List.of(FOLDER, SHARED_FILE)))
                .hasFieldOrPropertyWithValue("code", DocumentAiErrorCode.SCOPE_FORBIDDEN);
        assertThatThrownBy(() ->
                        service.start(ME, TENANT, "질문", null, List.of(FOLDER, SHARED_FILE, new PartitionKey(ME, 70))))
                .hasFieldOrPropertyWithValue("code", DocumentAiErrorCode.SCOPE_TOO_LARGE);
        verify(qa, never()).ask(anyInt(), any(), any(QaQuery.class));
    }

    @Test
    void 이어_묻기는_대화_범위와_최근_턴을_넘긴다() {
        var items = List.of(new ScopeItem(ME, 50, "영업팀", true));
        when(repository.find(7L, ME)).thenReturn(Optional.of(conversation(7, items, 2)));
        when(repository.findRecentTurns(7L, 2))
                .thenReturn(List.of(turn(1, "A계약 알려줘", "공급 계약 [1]"), turn(2, "금액은?", null)));
        when(repository.insertTurn(anyLong(), any(), any()))
                .thenAnswer(inv -> inv.<Turn>getArgument(1).withSeq(71L));

        var view = service.reply(ME, TENANT, 7L, "그거 언제까지?", null);

        ArgumentCaptor<QaQuery> query = ArgumentCaptor.forClass(QaQuery.class);
        verify(qa).ask(eq(ME), eq(TENANT), query.capture());
        assertThat(query.getValue())
                .isEqualTo(new QaQuery(
                        "그거 언제까지?",
                        List.of(FOLDER),
                        List.of(new QaTurn("A계약 알려줘", "공급 계약 [1]"), new QaTurn("금액은?", null))));
        assertThat(view.turn().turnSeq()).isEqualTo(71L);
        verify(qa).requireEnabled(TENANT);
    }

    @Test
    void 흘려_받아도_답이_다_나온_뒤_한_번만_저장하고_실패하면_남기지_않는다() {
        when(repository.find(7L, ME)).thenReturn(Optional.of(conversation(7, List.of(), 1)));
        when(repository.insertTurn(anyLong(), any(), any()))
                .thenAnswer(inv -> inv.<Turn>getArgument(1).withSeq(71L));
        List<String> texts = new ArrayList<>();
        when(qa.ask(eq(ME), eq(TENANT), any(QaQuery.class), any())).thenAnswer(inv -> {
            inv.<Consumer<String>>getArgument(3).accept("답");
            verify(repository, never()).insertTurn(anyLong(), any(), any());
            return answered();
        });

        var view = service.reply(ME, TENANT, 7L, "그거 언제까지?", null, texts::add);

        assertThat(texts).containsExactly("답");
        assertThat(view.turn().answer()).isEqualTo("답 [1]");
        verify(repository).insertTurn(eq(7L), any(), any());

        when(qa.ask(eq(ME), eq(TENANT), any(QaQuery.class), any()))
                .thenThrow(ApiRuntimeException.type(DocumentAiErrorCode.ANSWER_FAILED));
        assertThatThrownBy(() -> service.reply(ME, TENANT, 7L, "또?", null, texts::add))
                .hasFieldOrPropertyWithValue("code", DocumentAiErrorCode.ANSWER_FAILED);
        verify(repository).insertTurn(anyLong(), any(), any()); // 앞의 한 번뿐
    }

    @Test
    void 남의_대화는_404_턴_상한이면_409() {
        when(repository.find(8L, ME)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.reply(ME, TENANT, 8L, "q", null))
                .hasFieldOrPropertyWithValue("code", DocumentAiErrorCode.CONVERSATION_NOT_FOUND);
        assertThatThrownBy(() -> service.get(ME, 8L))
                .hasFieldOrPropertyWithValue("code", DocumentAiErrorCode.CONVERSATION_NOT_FOUND);
        assertThatThrownBy(() -> service.delete(ME, 8L))
                .hasFieldOrPropertyWithValue("code", DocumentAiErrorCode.CONVERSATION_NOT_FOUND);

        when(repository.find(7L, ME)).thenReturn(Optional.of(conversation(7, List.of(), 3)));
        assertThatThrownBy(() -> service.reply(ME, TENANT, 7L, "q", null))
                .hasFieldOrPropertyWithValue("code", DocumentAiErrorCode.CONVERSATION_FULL);
        verify(qa, never()).ask(anyInt(), any(), any(QaQuery.class));
    }

    @Test
    void 다시_열면_지금_볼_수_없는_범위와_출처를_표시하고_출처_이름과_앞부분을_감춘다() {
        var items = List.of(new ScopeItem(ME, 50, "영업팀", true), new ScopeItem(OWNER, 60, "계약서.pdf", false));
        when(repository.find(7L, ME)).thenReturn(Optional.of(conversation(7, items, 1)));
        var gone = new QaSource(2, OWNER, 60, "계약서.pdf", 1, "비밀 조항");
        when(repository.findTurns(7L))
                .thenReturn(List.of(new Turn(
                        1,
                        "q",
                        "q",
                        QaStatus.ANSWERED,
                        "답 [1][2]",
                        List.of(new QaSource(1, ME, 51, "목표.docx", null, "목표"), gone),
                        "m",
                        null,
                        List.of(),
                        NOW)));
        viewable.addAll(Set.of(FOLDER, new PartitionKey(ME, 51))); // 계약서 공유가 풀렸다

        var detail = service.get(ME, 7L);

        assertThat(detail.scope())
                .extracting(AssistantViews.ScopeView::available)
                .containsExactly(true, false);
        assertThat(detail.turns().getFirst().sources())
                .extracting(
                        AssistantViews.SourceView::name,
                        AssistantViews.SourceView::snippet,
                        AssistantViews.SourceView::available)
                .containsExactly(tuple("목표.docx", "목표", true), tuple(null, null, false));
    }

    @Test
    void 찾기로_고르면_조건을_해석해_요청자_권한으로_찾고_FILES_턴을_저장한다() {
        route = new Route.Search(
                new SearchFilesArgs("견적서", null, null, "김철수", Period.LAST_MONTH, null, null, null, null, null),
                new LlmUsage(90, 20),
                "router");
        var kim = new Owner("cs.kim@acme.com", "김철수");
        when(directory.findByName(TENANT, "김철수", 5)).thenReturn(List.of(kim));
        var hit = new FileHit(OWNER, 501, "견적서_A사.xlsx", ResourceType.FILE, "xlsx", "김철수", 100L, NOW, null);
        when(fileSearch.search(eq(ME), any(), any(), eq(20))).thenReturn(List.of(hit));
        stubNewConversation();

        var started = searching.start(ME, TENANT, "지난달 김철수가 올린 견적서 찾아줘", null, List.of());

        var criteria = new FileSearchCriteria(
                "견적서",
                null,
                null,
                "김철수",
                List.of(kim),
                Period.LAST_MONTH,
                LocalDate.of(2026, 11, 1),
                LocalDate.of(2026, 11, 30),
                ResourceSortField.UPDATE,
                SortOrder.DESC);
        verify(fileSearch).search(ME, criteria, Set.of(), 20);
        verify(qa, never()).ask(anyInt(), any(), any(QaQuery.class));
        var turn = started.turn().turn();
        assertThat(turn.status()).isEqualTo(QaStatus.FILES);
        assertThat(turn.criteria()).isEqualTo(criteria);
        assertThat(turn.answer()).isNull();
        assertThat(started.turn().files())
                .singleElement()
                .satisfies(f -> assertThat(f.available()).isTrue());
        verify(repository).insertTurn(eq(7L), any(), eq(new LlmUsage(90, 20)));
    }

    @Test
    void 묻기로_고르면_라우터가_풀어_쓴_질문으로_근거를_찾고_토큰을_합친다() {
        var items = List.of(new ScopeItem(ME, 50, "영업팀", true));
        when(repository.find(7L, ME)).thenReturn(Optional.of(conversation(7, items, 1)));
        when(repository.findRecentTurns(7L, 2)).thenReturn(List.of(turn(1, "A계약 알려줘", "공급 계약 [1]")));
        when(qa.recent(any())).thenAnswer(inv -> inv.getArgument(0));
        when(repository.insertTurn(anyLong(), any(), any()))
                .thenAnswer(inv -> inv.<Turn>getArgument(1).withSeq(71L));

        searching.reply(ME, TENANT, 7L, "그거 언제까지?", null);

        ArgumentCaptor<QaQuery> query = ArgumentCaptor.forClass(QaQuery.class);
        verify(qa).ask(eq(ME), eq(TENANT), query.capture());
        assertThat(query.getValue().searchQuestion()).isEqualTo("독립 질문");
        assertThat(query.getValue().question()).isEqualTo("그거 언제까지?");
        verify(repository).insertTurn(eq(7L), any(), eq(new LlmUsage(8, 3)));
    }

    @Test
    void 라우터가_실패하거나_조건이_비면_묻기로_내려간다() {
        stubNewConversation();
        route = null;
        searching.start(ME, TENANT, "질문", null, List.of());
        route = new Route.Search(
                new SearchFilesArgs(null, null, null, null, null, null, null, null, ResourceSortField.SIZE, null),
                LlmUsage.NONE,
                "router");
        searching.start(ME, TENANT, "질문", null, List.of());

        ArgumentCaptor<QaQuery> query = ArgumentCaptor.forClass(QaQuery.class);
        verify(qa, times(2)).ask(eq(ME), eq(TENANT), query.capture());
        assertThat(query.getAllValues())
                .extracting(QaQuery::searchQuestion)
                .containsOnlyNulls(); // 재작성은 Q&A 가(A 단계 그대로)
        verify(fileSearch, never()).search(anyInt(), any(), any(), anyInt());
    }

    @Test
    void 칩_재검색은_라우터_없이_테넌트에서_다시_확인한_소유자로_찾는다() {
        when(repository.find(7L, ME)).thenReturn(Optional.of(conversation(7, List.of(), 1)));
        when(repository.insertTurn(anyLong(), any(), any()))
                .thenAnswer(inv -> inv.<Turn>getArgument(1).withSeq(72L));
        var kim = new Owner("cs.kim@acme.com", "김철수");
        when(directory.findByUserIds(TENANT, List.of("cs.kim@acme.com", "other-tenant@x.com")))
                .thenReturn(List.of(kim));
        var edited = new FileSearchCriteria(
                "견적서",
                FileType.PDF,
                null,
                "김철수",
                List.of(new Owner("cs.kim@acme.com", null), new Owner("other-tenant@x.com", null)),
                null,
                null,
                null,
                null,
                null);

        var view = searching.reply(ME, TENANT, 7L, null, edited);

        assertThat(routed).isEmpty();
        ArgumentCaptor<FileSearchCriteria> criteria = ArgumentCaptor.forClass(FileSearchCriteria.class);
        verify(fileSearch).search(eq(ME), criteria.capture(), eq(Set.of()), eq(20));
        assertThat(criteria.getValue().owners()).containsExactly(kim);
        // 칩 재검색은 빈 질문으로 남긴다 — 화면이 구분하고, 다음 맥락에는 조건 요약이 들어간다
        assertThat(view.turn().question()).isEmpty();
        assertThat(view.turn().toQaTurn().question()).isEqualTo("견적서 · PDF · 김철수");
        verify(repository).insertTurn(eq(7L), any(), eq(LlmUsage.NONE));
    }

    @Test
    void 소유자와_맞는_사용자가_없으면_검색하지_않고_0건() {
        route = new Route.Search(
                new SearchFilesArgs("견적서", null, null, "없는사람", null, null, null, null, null, null),
                LlmUsage.NONE,
                "router");
        when(directory.findByName(any(), any(), anyInt())).thenReturn(List.of());
        stubNewConversation();

        var started = searching.start(ME, TENANT, "없는사람 견적서", null, List.of());

        verify(fileSearch, never()).search(anyInt(), any(), any(), anyInt());
        assertThat(started.turn().turn().status()).isEqualTo(QaStatus.FILES);
        assertThat(started.turn().turn().criteria().ownerUnmatched()).isTrue();
    }

    @Test
    void 범위가_있는_대화의_찾기는_지금_볼_수_있는_범위만_넘기고_모두_빠지면_찾지_않는다() {
        route = new Route.Search(
                new SearchFilesArgs("견적서", null, null, null, null, null, null, null, null, null),
                LlmUsage.NONE,
                "router");
        var items = List.of(new ScopeItem(ME, 50, "영업팀", true), new ScopeItem(OWNER, 60, "공유폴더", true));
        when(repository.find(7L, ME)).thenReturn(Optional.of(conversation(7, items, 1)));
        when(repository.insertTurn(anyLong(), any(), any()))
                .thenAnswer(inv -> inv.<Turn>getArgument(1).withSeq(73L));
        viewable.add(FOLDER); // 공유폴더는 공유가 풀렸다

        searching.reply(ME, TENANT, 7L, "견적서 찾아줘", null);
        verify(fileSearch).search(eq(ME), any(), eq(Set.of(FOLDER)), eq(20));

        viewable.clear();
        var view = searching.reply(ME, TENANT, 7L, "견적서 찾아줘", null);
        assertThat(view.turn().status()).isEqualTo(QaStatus.SCOPE_UNAVAILABLE);
        verify(fileSearch, times(1)).search(anyInt(), any(), any(), anyInt());
    }

    @Test
    void 자연어_검색이_꺼져_있으면_칩_재검색은_503() {
        when(repository.find(7L, ME)).thenReturn(Optional.of(conversation(7, List.of(), 1)));
        var criteria = new FileSearchCriteria("견적서", null, null, null, List.of(), null, null, null, null, null);

        assertThatThrownBy(() -> service.reply(ME, TENANT, 7L, null, criteria))
                .hasFieldOrPropertyWithValue("code", DocumentAiErrorCode.DISABLED);
        assertThatThrownBy(() -> searching.reply(
                        ME,
                        TENANT,
                        7L,
                        null,
                        new FileSearchCriteria(null, null, null, null, List.of(), null, null, null, null, null)))
                .hasFieldOrPropertyWithValue("code", DocumentAiErrorCode.QUESTION_INVALID);
    }

    @Test
    void 다시_열면_지금_볼_수_없는_찾기_결과는_이름을_감춘다() {
        when(repository.find(7L, ME)).thenReturn(Optional.of(conversation(7, List.of(), 1)));
        var criteria = new FileSearchCriteria(
                "견적서", null, null, null, List.of(), null, null, null, ResourceSortField.UPDATE, SortOrder.DESC);
        when(repository.findTurns(7L))
                .thenReturn(List.of(new Turn(
                        1,
                        "q",
                        "견적서",
                        QaStatus.FILES,
                        null,
                        List.of(),
                        "router",
                        criteria,
                        List.of(
                                new FileHit(ME, 51, "견적서.xlsx", ResourceType.FILE, "xlsx", "나", 1L, NOW, null),
                                new FileHit(
                                        OWNER,
                                        60,
                                        "비밀 견적서.pdf",
                                        ResourceType.FILE,
                                        "pdf",
                                        "남",
                                        2L,
                                        NOW,
                                        "<em>견적서</em>")),
                        NOW)));
        viewable.add(new PartitionKey(ME, 51));

        var files = service.get(ME, 7L).turns().getFirst().files();

        assertThat(files)
                .extracting(f -> f.hit().name(), f -> f.hit().contentHighlight(), AssistantViews.FileView::available)
                .containsExactly(tuple("견적서.xlsx", null, true), tuple(null, null, false));
    }

    @Test
    void 찾기_턴은_다음_맥락에_파일_이름_없이_조건과_건수만_남긴다() {
        var criteria = new FileSearchCriteria(
                "견적서",
                null,
                null,
                null,
                List.of(),
                Period.RANGE,
                LocalDate.of(2026, 11, 1),
                LocalDate.of(2026, 11, 30),
                null,
                null);
        var turn = new Turn(
                1,
                "견적서 찾아줘",
                "견적서",
                QaStatus.FILES,
                null,
                List.of(),
                "router",
                criteria,
                List.of(new FileHit(ME, 51, "비밀.xlsx", ResourceType.FILE, "xlsx", "나", 1L, NOW, null)),
                NOW);

        assertThat(turn.toQaTurn())
                .isEqualTo(new QaTurn("견적서 찾아줘", "[file search: 견적서 · 2026-11-01~2026-11-30 -> 1 files]"));
    }

    @Test
    void 이어_찾기는_저장된_직전_조건에_이번에_말한_조건만_덮어쓴다() {
        var kim = new Owner("cs.kim@acme.com", "김철수");
        var previous = new FileSearchCriteria(
                "견적서",
                null,
                null,
                "김철수",
                List.of(kim),
                Period.LAST_MONTH,
                LocalDate.of(2026, 11, 1),
                LocalDate.of(2026, 11, 30),
                ResourceSortField.UPDATE,
                SortOrder.DESC);
        stubReply(List.of(turn(1, "휴가 규정", "15일 [1]"), searched(2, previous, hit(501), hit(502))));
        when(directory.findByUserIds(TENANT, List.of("cs.kim@acme.com"))).thenReturn(List.of(kim));
        route = new Route.Search(
                new SearchFilesArgs(null, FileType.PDF, null, null, null, null, null, null, null, null, true),
                LlmUsage.NONE,
                "router");

        searching.reply(ME, TENANT, 7L, "그중에 PDF만", null);

        verify(fileSearch)
                .search(
                        ME,
                        new FileSearchCriteria(
                                "견적서",
                                FileType.PDF,
                                null,
                                "김철수",
                                List.of(kim),
                                Period.LAST_MONTH,
                                LocalDate.of(2026, 11, 1),
                                LocalDate.of(2026, 11, 30),
                                ResourceSortField.UPDATE,
                                SortOrder.DESC),
                        Set.of(),
                        20);
    }

    @Test
    void 이어_찾기인데_앞선_턴에_찾기가_없으면_이번_조건만으로_찾는다() {
        stubReply(List.of(turn(1, "휴가 규정", "15일 [1]")));
        route = new Route.Search(
                new SearchFilesArgs(null, FileType.PDF, null, null, null, null, null, null, null, null, true),
                LlmUsage.NONE,
                "router");

        searching.reply(ME, TENANT, 7L, "그중에 PDF만", null);

        ArgumentCaptor<FileSearchCriteria> criteria = ArgumentCaptor.forClass(FileSearchCriteria.class);
        verify(fileSearch).search(eq(ME), criteria.capture(), eq(Set.of()), eq(20));
        assertThat(criteria.getValue())
                .extracting(FileSearchCriteria::keyword, FileSearchCriteria::fileType)
                .containsExactly(null, FileType.PDF);
    }

    @Test
    void 직전_결과에_대한_질문은_그_결과를_근거_범위로_묻는다_상한까지() {
        var previous = new FileSearchCriteria(
                "견적서", null, null, null, List.of(), null, null, null, ResourceSortField.UPDATE, SortOrder.DESC);
        stubReply(List.of(searched(1, previous, hit(501), hit(502), hit(503))));
        route = new Route.Ask("견적서 중 가장 비싼 금액", true, new LlmUsage(5, 1), "router");

        searching.reply(ME, TENANT, 7L, "그중에 제일 비싼 게 얼마야?", null);

        ArgumentCaptor<QaQuery> query = ArgumentCaptor.forClass(QaQuery.class);
        verify(qa).ask(eq(ME), eq(TENANT), query.capture());
        // max-scope-resources 2 — 결과 순서(최근 수정 순)대로
        assertThat(query.getValue().scope())
                .containsExactly(new PartitionKey(OWNER, 501), new PartitionKey(OWNER, 502));
        assertThat(query.getValue().searchQuestion()).isEqualTo("견적서 중 가장 비싼 금액");
    }

    @Test
    void 직전_찾기가_0건이면_그중에_묻기는_다른_문서로_넓히지_않고_근거_없음() {
        var previous = new FileSearchCriteria(
                "견적서", null, null, null, List.of(), null, null, null, ResourceSortField.UPDATE, SortOrder.DESC);
        stubReply(List.of(searched(1, previous)));
        route = new Route.Ask("견적서 중 가장 비싼 금액", true, new LlmUsage(5, 1), "router");

        var view = searching.reply(ME, TENANT, 7L, "그중에 제일 비싼 게 얼마야?", null);

        verify(qa, never()).ask(anyInt(), any(), any(QaQuery.class));
        assertThat(view.turn().status()).isEqualTo(QaStatus.NO_SOURCES);
        verify(repository).insertTurn(eq(7L), any(), eq(new LlmUsage(5, 1)));
    }

    @Test
    void 직전_결과와_상관없는_질문은_대화_범위로_묻는다() {
        var previous = new FileSearchCriteria(
                "견적서", null, null, null, List.of(), null, null, null, ResourceSortField.UPDATE, SortOrder.DESC);
        stubReply(List.of(searched(1, previous, hit(501))));
        route = new Route.Ask("휴가 규정", false, LlmUsage.NONE, "router");

        searching.reply(ME, TENANT, 7L, "휴가 규정 알려줘", null);

        ArgumentCaptor<QaQuery> query = ArgumentCaptor.forClass(QaQuery.class);
        verify(qa).ask(eq(ME), eq(TENANT), query.capture());
        assertThat(query.getValue().scope()).isEmpty();
    }

    private void stubReply(List<Turn> recent) {
        when(repository.find(7L, ME)).thenReturn(Optional.of(conversation(7, List.of(), recent.size())));
        when(repository.findRecentTurns(7L, 2)).thenReturn(recent);
        when(qa.recent(any())).thenAnswer(inv -> inv.getArgument(0));
        when(repository.insertTurn(anyLong(), any(), any()))
                .thenAnswer(inv -> inv.<Turn>getArgument(1).withSeq(80L));
    }

    private static Turn searched(long seq, FileSearchCriteria criteria, FileHit... files) {
        return Turn.found("찾아줘", criteria, List.of(files), "router", NOW).withSeq(seq);
    }

    private static FileHit hit(long resourceSeq) {
        return new FileHit(
                OWNER, resourceSeq, "견적서_" + resourceSeq + ".pdf", ResourceType.FILE, "pdf", "김철수", 100L, NOW, null);
    }

    @Test
    void 제목은_첫_질문_앞부분() {
        assertThat(AssistantService.title(" 가\n나 ")).isEqualTo("가 나");
        assertThat(AssistantService.title("가".repeat(60))).isEqualTo("가".repeat(50) + "…");
    }

    private void stubNewConversation() {
        when(repository.insertConversation(eq(ME), eq(TENANT), any(), any(), any()))
                .thenReturn(7L);
        when(repository.insertTurn(eq(7L), any(), any()))
                .thenAnswer(inv -> inv.<Turn>getArgument(1).withSeq(70L));
        when(repository.find(7L, ME)).thenReturn(Optional.of(conversation(7, List.of(), 1)));
    }

    private AssistantService service(boolean searchEnabled) {
        var property = property(Map.of(
                "assistant.max-scope-resources", "2",
                "assistant.max-turns", "3",
                "assistant.search.enabled", String.valueOf(searchEnabled),
                "qa.history-turns", "2"));
        var clock = Clock.fixed(NOW, ZoneOffset.UTC);
        return new AssistantService(
                qa,
                guard,
                repository,
                router,
                new CriteriaResolver(directory, 5, clock),
                fileSearch,
                tx,
                property,
                clock);
    }

    private static QaAnswer answered() {
        return new QaAnswer(
                QaStatus.ANSWERED,
                "답 [1]",
                "m",
                List.of(new QaSource(1, ME, 51, "목표.docx", null, "목표")),
                "검색 질문",
                new LlmUsage(3, 2));
    }

    private static Conversation conversation(long seq, List<ScopeItem> scope, int turns) {
        return new Conversation(seq, ME, TENANT, "제목", scope, turns, NOW, NOW);
    }

    private static Turn turn(long seq, String question, String answer) {
        return new Turn(
                seq,
                question,
                question,
                answer == null ? QaStatus.NO_SOURCES : QaStatus.ANSWERED,
                answer,
                List.of(),
                "m",
                null,
                List.of(),
                NOW);
    }

    private static DocumentAiProperty property(Map<String, String> values) {
        var source = new MapConfigurationPropertySource(values.entrySet().stream()
                .collect(Collectors.toMap(e -> "stowbase.document." + e.getKey(), Map.Entry::getValue)));
        return new Binder(source).bindOrCreate("stowbase.document", Bindable.of(DocumentAiProperty.class));
    }
}
