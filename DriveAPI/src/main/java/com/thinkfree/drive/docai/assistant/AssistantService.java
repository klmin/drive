package com.thinkfree.drive.docai.assistant;

import com.thinkfree.drive.docai.assistant.AssistantViews.ConversationDetail;
import com.thinkfree.drive.docai.assistant.AssistantViews.ScopeView;
import com.thinkfree.drive.docai.assistant.AssistantViews.Started;
import com.thinkfree.drive.docai.assistant.AssistantViews.TurnView;
import com.thinkfree.drive.docai.config.DocumentAiProperty;
import com.thinkfree.drive.docai.exception.DocumentAiErrorCode;
import com.thinkfree.drive.docai.qa.DocumentAccessGuard;
import com.thinkfree.drive.docai.qa.DocumentQaService;
import com.thinkfree.drive.docai.qa.QaAnswer;
import com.thinkfree.drive.docai.qa.QaQuery;
import com.thinkfree.drive.docai.qa.QaSource;
import com.thinkfree.drive.global.exception.ApiRuntimeException;
import com.thinkfree.drive.partition.PartitionKey;
import lombok.RequiredArgsConstructor;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * AI 어시스턴트 대화(ai-assistant.md §1) — 범위를 정해 대화를 만들고, 앞선 턴을 맥락으로 이어 묻는다.
 * <p>
 * LLM 호출 중에는 트랜잭션을 잡지 않는다: 답이 나온 뒤 턴(질문 + 답변)을 한 트랜잭션으로 쓴다. 실패한 턴은 남지 않는다.
 * 범위 권한은 만들 때 모두 있어야 하고(없으면 403), 턴마다·조회마다 다시 본다(그 사이 풀린 공유는 범위·출처에서 빠진다).
 */
@RequiredArgsConstructor
public class AssistantService {

    private static final int TITLE_CHARS = 50;

    private final DocumentQaService qaService;
    private final DocumentAccessGuard accessGuard;
    private final AssistantConversationRepository repository;
    private final TransactionTemplate tx;
    private final DocumentAiProperty property;
    private final Clock clock;

    public Started start(int requestUserSeq, Integer tenantSeq, String question, List<PartitionKey> scope) {
        qaService.requireEnabled(tenantSeq);
        String q = qaService.validQuestion(question);
        List<ScopeItem> items = scopeItems(requestUserSeq, scope);

        QaAnswer answer = qaService.ask(requestUserSeq, tenantSeq, new QaQuery(q, items.stream().map(ScopeItem::key).toList(), List.of()));

        Instant now = now();
        return tx.execute(s -> {
            long conversationSeq = repository.insertConversation(requestUserSeq, tenantSeq, title(q), items, now);
            Turn turn = save(conversationSeq, q, answer, now);
            Conversation conversation = repository.find(conversationSeq, requestUserSeq).orElseThrow();
            return new Started(conversation, items.stream().map(i -> new ScopeView(i, true)).toList(), TurnView.fresh(turn));
        });
    }

    public TurnView reply(int requestUserSeq, Integer tenantSeq, long conversationSeq, String question) {
        qaService.requireEnabled(tenantSeq);
        Conversation conversation = require(requestUserSeq, conversationSeq);
        if (conversation.turnCount() >= property.assistant().maxTurns()) {
            throw ApiRuntimeException.type(DocumentAiErrorCode.CONVERSATION_FULL);
        }
        String q = qaService.validQuestion(question);
        var history = repository.findRecentTurns(conversationSeq, property.qa().historyTurns()).stream().map(Turn::toQaTurn).toList();

        QaAnswer answer = qaService.ask(requestUserSeq, tenantSeq, new QaQuery(q, conversation.scopeKeys(), history));

        Instant now = now();
        return TurnView.fresh(tx.execute(s -> save(conversationSeq, q, answer, now)));
    }

    /** 대화와 턴 — 범위·출처는 지금 권한으로 다시 본다 */
    public ConversationDetail get(int requestUserSeq, long conversationSeq) {
        Conversation conversation = require(requestUserSeq, conversationSeq);
        List<Turn> turns = repository.findTurns(conversationSeq);
        List<PartitionKey> keys = Stream.concat(conversation.scopeKeys().stream(),
                                                turns.stream().flatMap(t -> t.sources().stream()).map(s -> new PartitionKey(s.driveUserSeq(), s.resourceSeq())))
                                        .distinct()
                                        .toList();
        Set<PartitionKey> viewable = accessGuard.viewable(requestUserSeq, keys);
        return new ConversationDetail(conversation,
                                      conversation.scope().stream().map(i -> new ScopeView(i, viewable.contains(i.key()))).toList(),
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

    /** 범위 리소스 — 모두 지금 볼 수 있어야 한다(하나라도 아니면 403, 무엇이 안 되는지는 알려 주지 않는다) */
    private List<ScopeItem> scopeItems(int requestUserSeq, List<PartitionKey> scope) {
        List<PartitionKey> keys = List.copyOf(new LinkedHashSet<>(scope));
        if (keys.isEmpty()) {
            return List.of();
        }
        if (keys.size() > property.assistant().maxScopeResources()) {
            throw ApiRuntimeException.type(DocumentAiErrorCode.SCOPE_TOO_LARGE);
        }
        Map<PartitionKey, ScopeItem> items = repository.findScopeItems(keys).stream().collect(Collectors.toMap(ScopeItem::key, Function.identity()));
        if (items.size() != keys.size() || !accessGuard.viewable(requestUserSeq, keys).containsAll(keys)) {
            throw ApiRuntimeException.type(DocumentAiErrorCode.SCOPE_FORBIDDEN);
        }
        return keys.stream().map(items::get).toList();   // 고른 순서대로(칩 순서)
    }

    private Conversation require(int requestUserSeq, long conversationSeq) {
        return repository.find(conversationSeq, requestUserSeq).orElseThrow(() -> ApiRuntimeException.type(DocumentAiErrorCode.CONVERSATION_NOT_FOUND));
    }

    private Turn save(long conversationSeq, String question, QaAnswer answer, Instant now) {
        List<QaSource> sources = answer.sources();
        long turnSeq = repository.insertTurn(conversationSeq, question, answer.searchQuestion(), answer.status(), answer.answer(), sources, answer.model(),
                                             answer.usage(), now);
        return new Turn(turnSeq, question, answer.searchQuestion(), answer.status(), answer.answer(), sources, answer.model(), now);
    }

    /** 목록 커서가 밀리초 단위라 저장 시각도 맞춘다 */
    private Instant now() {
        return clock.instant().truncatedTo(ChronoUnit.MILLIS);
    }

    static String title(String question) {
        String flat = question.replaceAll("\\s+", " ").strip();
        return flat.length() <= TITLE_CHARS ? flat : flat.substring(0, TITLE_CHARS) + "…";
    }
}
