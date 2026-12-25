package com.stowbase.content.docai.assistant;

import com.stowbase.common.exception.ApiRuntimeException;
import com.stowbase.content.docai.assistant.AssistantViews.ConversationDetail;
import com.stowbase.content.docai.assistant.AssistantViews.FileView;
import com.stowbase.content.docai.assistant.AssistantViews.ScopeView;
import com.stowbase.content.docai.assistant.AssistantViews.Started;
import com.stowbase.content.docai.assistant.AssistantViews.TurnView;
import com.stowbase.content.docai.assistant.route.AssistantRouter;
import com.stowbase.content.docai.assistant.route.Route;
import com.stowbase.content.docai.assistant.search.CriteriaResolver;
import com.stowbase.content.docai.assistant.search.FileHit;
import com.stowbase.content.docai.assistant.search.FileSearchCriteria;
import com.stowbase.content.docai.assistant.search.FileSearchPort;
import com.stowbase.content.docai.config.DocumentAiProperty;
import com.stowbase.content.docai.exception.DocumentAiErrorCode;
import com.stowbase.content.docai.llm.LlmUsage;
import com.stowbase.content.docai.qa.DocumentAccessGuard;
import com.stowbase.content.docai.qa.DocumentQaService;
import com.stowbase.content.docai.qa.QaAnswer;
import com.stowbase.content.docai.qa.QaQuery;
import com.stowbase.content.docai.qa.QaStatus;
import com.stowbase.content.docai.qa.QaTurn;
import com.stowbase.drive.partition.PartitionKey;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * AI 어시스턴트 대화(ai-assistant.md §1, ai-assistant-nl-search.md §1) — 범위를 정해 대화를 만들고, 앞선 턴을 맥락으로 이어 묻거나 찾는다.
 * <p>
 * 자연어 검색이 켜져 있으면 라우터(LLM)가 턴마다 찾기/묻기를 고르고 인자만 만든다. 조건 해석·검색·권한은 서버가 한다.
 * 칩을 지운 재검색(조건 직접 입력)은 LLM 을 거치지 않는다.
 * <p>
 * LLM 호출 중에는 트랜잭션을 잡지 않는다: 결과가 나온 뒤 턴을 한 트랜잭션으로 쓴다. 실패한 턴은 남지 않는다.
 * 범위 권한은 만들 때 모두 있어야 하고(없으면 403), 턴마다·조회마다 다시 본다(그 사이 풀린 공유는 범위·출처·결과에서 빠진다).
 */
@Slf4j
@RequiredArgsConstructor
public class AssistantService {

    private static final int TITLE_CHARS = 50;

    private final DocumentQaService qaService;
    private final DocumentAccessGuard accessGuard;
    private final AssistantConversationRepository repository;
    private final AssistantRouter router;
    private final CriteriaResolver criteriaResolver;
    private final FileSearchPort fileSearch;
    private final TransactionTemplate tx;
    private final DocumentAiProperty property;
    private final Clock clock;

    /**
     * @param question 질문 — criteria 가 있으면 생략할 수 있다(빈 질문으로 저장해 칩 재검색 턴임을 남긴다. 제목·맥락은 조건 요약)
     * @param criteria 칩 재검색 조건 — 있으면 라우터 없이 그대로 찾는다
     */
    public Started start(
            int requestUserSeq,
            Integer tenantSeq,
            String question,
            FileSearchCriteria criteria,
            List<PartitionKey> scope) {
        return start(requestUserSeq, tenantSeq, question, criteria, scope, (Asker)
                query -> qaService.ask(requestUserSeq, tenantSeq, query));
    }

    /** {@link #start(int, Integer, String, FileSearchCriteria, List)} — 답변을 만들어지는 대로 {@code onText} 에 흘린다. 저장은 다 만든 뒤 한 번 */
    public Started start(
            int requestUserSeq,
            Integer tenantSeq,
            String question,
            FileSearchCriteria criteria,
            List<PartitionKey> scope,
            Consumer<String> onText) {
        return start(requestUserSeq, tenantSeq, question, criteria, scope, (Asker)
                query -> qaService.ask(requestUserSeq, tenantSeq, query, onText));
    }

    private Started start(
            int requestUserSeq,
            Integer tenantSeq,
            String question,
            FileSearchCriteria criteria,
            List<PartitionKey> scope,
            Asker asker) {
        qaService.requireEnabled(tenantSeq);
        List<ScopeItem> items = scopeItems(requestUserSeq, scope);

        Outcome outcome = respond(
                requestUserSeq,
                tenantSeq,
                question,
                criteria,
                items.stream().map(ScopeItem::key).toList(),
                List.of(),
                asker);

        return tx.execute(s -> {
            long conversationSeq = repository.insertConversation(
                    requestUserSeq,
                    tenantSeq,
                    title(outcome.turn().displayQuestion()),
                    items,
                    outcome.turn().createdAt());
            Turn turn = repository.insertTurn(conversationSeq, outcome.turn(), outcome.usage());
            Conversation conversation =
                    repository.find(conversationSeq, requestUserSeq).orElseThrow();
            return new Started(
                    conversation,
                    items.stream().map(i -> new ScopeView(i, true)).toList(),
                    TurnView.fresh(turn));
        });
    }

    public TurnView reply(
            int requestUserSeq, Integer tenantSeq, long conversationSeq, String question, FileSearchCriteria criteria) {
        return reply(requestUserSeq, tenantSeq, conversationSeq, question, criteria, (Asker)
                query -> qaService.ask(requestUserSeq, tenantSeq, query));
    }

    /** {@link #reply(int, Integer, long, String, FileSearchCriteria)} — 답변을 만들어지는 대로 {@code onText} 에 흘린다. 저장은 다 만든 뒤 한 번 */
    public TurnView reply(
            int requestUserSeq,
            Integer tenantSeq,
            long conversationSeq,
            String question,
            FileSearchCriteria criteria,
            Consumer<String> onText) {
        return reply(requestUserSeq, tenantSeq, conversationSeq, question, criteria, (Asker)
                query -> qaService.ask(requestUserSeq, tenantSeq, query, onText));
    }

    private TurnView reply(
            int requestUserSeq,
            Integer tenantSeq,
            long conversationSeq,
            String question,
            FileSearchCriteria criteria,
            Asker asker) {
        qaService.requireEnabled(tenantSeq);
        Conversation conversation = require(requestUserSeq, conversationSeq);
        if (conversation.turnCount() >= property.assistant().maxTurns()) {
            throw ApiRuntimeException.type(DocumentAiErrorCode.CONVERSATION_FULL);
        }
        List<Turn> recent =
                repository.findRecentTurns(conversationSeq, property.qa().historyTurns());

        Outcome outcome =
                respond(requestUserSeq, tenantSeq, question, criteria, conversation.scopeKeys(), recent, asker);

        return TurnView.fresh(tx.execute(s -> repository.insertTurn(conversationSeq, outcome.turn(), outcome.usage())));
    }

    /** 대화와 턴 — 범위·출처·찾기 결과는 지금 권한으로 다시 본다 */
    public ConversationDetail get(int requestUserSeq, long conversationSeq) {
        Conversation conversation = require(requestUserSeq, conversationSeq);
        List<Turn> turns = repository.findTurns(conversationSeq);
        List<PartitionKey> keys = Stream.of(
                        conversation.scopeKeys().stream(),
                        turns.stream()
                                .flatMap(t -> t.sources().stream())
                                .map(s -> new PartitionKey(s.driveUserSeq(), s.resourceSeq())),
                        turns.stream().flatMap(t -> t.files().stream()).map(FileView::key))
                .flatMap(Function.identity())
                .distinct()
                .toList();
        Set<PartitionKey> viewable = accessGuard.viewable(requestUserSeq, keys);
        return new ConversationDetail(
                conversation,
                conversation.scope().stream()
                        .map(i -> new ScopeView(i, viewable.contains(i.key())))
                        .toList(),
                turns.stream().map(t -> TurnView.of(t, viewable)).toList());
    }

    public List<Conversation> list(int requestUserSeq, ConversationCursor cursor, int size) {
        return repository.findPage(requestUserSeq, cursor, size);
    }

    public void delete(int requestUserSeq, long conversationSeq) {
        if (!repository.delete(conversationSeq, requestUserSeq)) {
            throw ApiRuntimeException.type(DocumentAiErrorCode.CONVERSATION_NOT_FOUND);
        }
    }

    /**
     * 한 턴 — 칩 재검색이면 바로 찾고, 아니면 라우터가 찾기/묻기를 고른다(꺼져 있거나 실패하면 묻기).
     * 이어 찾기·직전 결과에 묻기는 저장된 직전 찾기 턴을 쓴다 — 화면이 조건·결과를 보내지 않는다(조작 방지).
     *
     * @param recent 앞선 턴(오래된 것부터)
     */
    private Outcome respond(
            int requestUserSeq,
            Integer tenantSeq,
            String question,
            FileSearchCriteria criteria,
            List<PartitionKey> scope,
            List<Turn> recent,
            Asker asker) {
        List<QaTurn> history = recent.stream().map(Turn::toQaTurn).toList();
        if (criteria != null) {
            requireSearchEnabled();
            FileSearchCriteria valid = criteriaResolver.revalidate(tenantSeq, criteria);
            if (valid.isEmpty()) {
                throw ApiRuntimeException.type(DocumentAiErrorCode.QUESTION_INVALID);
            }
            String q = question == null || question.isBlank() ? "" : qaService.validQuestion(question);
            return found(requestUserSeq, q, valid, scope, LlmUsage.NONE, null);
        }
        String q = qaService.validQuestion(question);
        if (!property.assistant().search().enabled()) {
            return asked(asker, new QaQuery(q, scope, history), LlmUsage.NONE);
        }
        return switch (route(requestUserSeq, q, history)) {
            case Route.Search search -> {
                Turn previous = search.args().refinePrevious() ? lastSearch(recent) : null;
                FileSearchCriteria resolved = previous == null
                        ? criteriaResolver.resolve(requestUserSeq, tenantSeq, search.args())
                        : criteriaResolver.refine(requestUserSeq, tenantSeq, previous.criteria(), search.args());
                // 조건이 하나도 없으면 전체 목록을 "결과" 로 보여 주지 않는다 — 묻기로
                yield resolved.isEmpty()
                        ? asked(asker, new QaQuery(q, scope, history), search.usage())
                        : found(requestUserSeq, q, resolved, scope, search.usage(), search.model());
            }
            case Route.Ask ask -> {
                Turn previous = ask.onPreviousResults() ? lastSearch(recent) : null;
                // 직전 찾기가 0건이면 "그중에" 는 볼 문서가 없다 — 대화 범위 전체로 넓혀 엉뚱한 근거로 답하지 않는다
                yield previous != null && previous.files().isEmpty()
                        ? new Outcome(
                                Turn.answered(q, QaAnswer.noSources(ask.question(), LlmUsage.NONE), now()), ask.usage())
                        : asked(
                                asker,
                                new QaQuery(
                                        q, previous == null ? scope : resultScope(previous), history, ask.question()),
                                ask.usage());
            }
        };
    }

    /**
     * 직전 찾기 결과(최대 max-scope-resources)를 근거 범위로 — 결과는 대화 범위 안에서 나왔으므로 그 안이다.
     * 지금 볼 수 없게 된 파일은 Q&A 가 다시 걸러 낸다.
     */
    private List<PartitionKey> resultScope(Turn previous) {
        return previous.files().stream()
                .map(FileView::key)
                .distinct()
                .limit(property.assistant().maxScopeResources())
                .toList();
    }

    /** 가장 최근 찾기 턴 — 라우터가 본 앞선 턴(history-turns) 안에서만 */
    private static Turn lastSearch(List<Turn> recent) {
        return recent.reversed().stream()
                .filter(t -> t.status() == QaStatus.FILES)
                .findFirst()
                .orElse(null);
    }

    /** 라우터가 실패해도 턴은 실패시키지 않는다 — A 단계처럼 묻는다(재작성은 Q&A 가) */
    private Route route(int requestUserSeq, String question, List<QaTurn> history) {
        try {
            return router.route(question, qaService.recent(history));
        } catch (RuntimeException e) {
            log.warn("[Assistant] route failed userSeq={}, asking instead", requestUserSeq, e);
            return new Route.Ask(null, LlmUsage.NONE, null);
        }
    }

    private Outcome asked(Asker asker, QaQuery query, LlmUsage routeUsage) {
        QaAnswer answer = asker.ask(query);
        return new Outcome(Turn.answered(query.question(), answer, now()), routeUsage.plus(answer.usage()));
    }

    /** 요청자 권한으로 찾는다 — 범위가 있으면 지금 볼 수 있는 범위 안에서만 */
    private Outcome found(
            int requestUserSeq,
            String question,
            FileSearchCriteria criteria,
            List<PartitionKey> scope,
            LlmUsage usage,
            String model) {
        Set<PartitionKey> within = scope.isEmpty() ? Set.of() : accessGuard.viewable(requestUserSeq, scope);
        if (!scope.isEmpty() && within.isEmpty()) {
            return new Outcome(Turn.answered(question, QaAnswer.scopeUnavailable(question), now()), usage);
        }
        List<FileHit> files = criteria.ownerUnmatched()
                ? List.of()
                : fileSearch.search(
                        requestUserSeq,
                        criteria,
                        within,
                        property.assistant().search().results());
        return new Outcome(Turn.found(question, criteria, files, model, now()), usage);
    }

    private void requireSearchEnabled() {
        if (!property.assistant().search().enabled()) {
            throw ApiRuntimeException.type(DocumentAiErrorCode.DISABLED);
        }
    }

    /** 범위 리소스 — 모두 지금 볼 수 있어야 한다(하나라도 아니면 403, 무엇이 안 되는지는 알려 주지 않는다) */
    private List<ScopeItem> scopeItems(int requestUserSeq, List<PartitionKey> scope) {
        List<PartitionKey> keys = List.copyOf(new LinkedHashSet<>(scope));
        if (keys.isEmpty()) {
            return List.of();
        }
        if (keys.size() > property.assistant().maxScopeResources()) {
            throw ApiRuntimeException.type(DocumentAiErrorCode.SCOPE_TOO_LARGE);
        }
        Map<PartitionKey, ScopeItem> items =
                repository.findScopeItems(keys).stream().collect(Collectors.toMap(ScopeItem::key, Function.identity()));
        if (items.size() != keys.size()
                || !accessGuard.viewable(requestUserSeq, keys).containsAll(keys)) {
            throw ApiRuntimeException.type(DocumentAiErrorCode.SCOPE_FORBIDDEN);
        }
        return keys.stream().map(items::get).toList(); // 고른 순서대로(칩 순서)
    }

    private Conversation require(int requestUserSeq, long conversationSeq) {
        return repository
                .find(conversationSeq, requestUserSeq)
                .orElseThrow(() -> ApiRuntimeException.type(DocumentAiErrorCode.CONVERSATION_NOT_FOUND));
    }

    /** 목록 커서가 밀리초 단위라 저장 시각도 맞춘다 */
    private Instant now() {
        return clock.instant().truncatedTo(ChronoUnit.MILLIS);
    }

    static String title(String question) {
        String flat = question.replaceAll("\\s+", " ").strip();
        return flat.length() <= TITLE_CHARS ? flat : flat.substring(0, TITLE_CHARS) + "…";
    }

    /** 저장할 턴과 거기 쓴 LLM 토큰(라우터 + 재작성 + 답변) */
    private record Outcome(Turn turn, LlmUsage usage) {}

    /** 묻기 — 요청자가 정해진 Q&A 호출(한 번에 받거나 흘려 받거나) */
    @FunctionalInterface
    private interface Asker {
        QaAnswer ask(QaQuery query);
    }
}
