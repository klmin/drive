package com.stowbase.content.docai.assistant;

import static com.stowbase.jooq.Tables.TB_AI_CONVERSATION;
import static com.stowbase.jooq.Tables.TB_AI_TURN;
import static com.stowbase.jooq.Tables.TB_RESOURCE;

import com.stowbase.content.docai.assistant.search.FileHit;
import com.stowbase.content.docai.assistant.search.FileSearchCriteria;
import com.stowbase.content.docai.llm.LlmUsage;
import com.stowbase.content.docai.qa.QaSource;
import com.stowbase.content.docai.qa.QaStatus;
import com.stowbase.drive.partition.PartitionKey;
import com.stowbase.drive.resource.enums.ResourceType;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.jooq.Condition;
import org.jooq.DSLContext;
import org.jooq.JSONB;
import org.jooq.Record;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Repository;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * AI 어시스턴트 대화 저장소(tb_ai_conversation · tb_ai_turn).
 * 문서 AI 가 꺼진 설치에서도 빈이다 — 켜져 있던 때 쌓인 대화를 사용자 삭제·보존 기간 정리가 지울 수 있게.
 */
@Repository
@RequiredArgsConstructor
public class AssistantConversationRepository {

    private static final TypeReference<List<ScopeItem>> SCOPE = new TypeReference<>() {};
    private static final TypeReference<List<QaSource>> SOURCES = new TypeReference<>() {};
    private static final TypeReference<List<FileHit>> FILES = new TypeReference<>() {};

    private final DSLContext dsl;
    private final JsonMapper jsonMapper;

    /** 범위로 고른 리소스 중 휴지통·삭제되지 않은 것 — 이름·폴더 여부 스냅숏 */
    public List<ScopeItem> findScopeItems(Collection<PartitionKey> keys) {
        if (keys.isEmpty()) {
            return List.of();
        }
        var r = TB_RESOURCE;
        Condition any = DSL.or(keys.stream()
                .map(k -> r.USER_SEQ.eq(k.sharedByUserSeq()).and(r.RESOURCE_SEQ.eq(k.resourceSeq())))
                .toList());
        return dsl.select(r.USER_SEQ, r.RESOURCE_SEQ, r.RESOURCE_NAME, r.RESOURCE_TYPE)
                .from(r)
                .where(any.and(r.IS_DELETE.eq(false)))
                .fetch(rec -> new ScopeItem(
                        rec.get(r.USER_SEQ),
                        rec.get(r.RESOURCE_SEQ),
                        rec.get(r.RESOURCE_NAME),
                        rec.get(r.RESOURCE_TYPE) == ResourceType.FOLDER));
    }

    public long insertConversation(int userSeq, Integer tenantSeq, String title, List<ScopeItem> scope, Instant now) {
        var c = TB_AI_CONVERSATION;
        return dsl.insertInto(c)
                .set(c.USER_SEQ, userSeq)
                .set(c.TENANT_SEQ, tenantSeq)
                .set(c.TITLE, title)
                .set(c.SCOPE, json(scope))
                .set(c.CREATED_DATE, now)
                .set(c.UPDATED_DATE, now)
                .returning(c.CONVERSATION_SEQ)
                .fetchOne(c.CONVERSATION_SEQ);
    }

    /** 턴을 쓰고 대화의 턴 수·마지막 시각을 올린다 — 호출하는 쪽 트랜잭션 안에서. 저장한 턴(seq 포함)을 돌려준다 */
    public Turn insertTurn(long conversationSeq, Turn turn, LlmUsage usage) {
        var t = TB_AI_TURN;
        long turnSeq = dsl.insertInto(t)
                .set(t.CONVERSATION_SEQ, conversationSeq)
                .set(t.QUESTION, turn.question())
                .set(t.SEARCH_QUESTION, turn.searchQuestion())
                .set(t.STATUS, turn.status().name())
                .set(t.ANSWER, turn.answer())
                .set(t.SOURCES, json(turn.sources()))
                .set(t.CRITERIA, turn.criteria() == null ? null : json(turn.criteria()))
                .set(t.FILES, json(turn.files()))
                .set(t.MODEL, turn.model())
                .set(t.INPUT_TOKENS, usage.inputTokens())
                .set(t.OUTPUT_TOKENS, usage.outputTokens())
                .set(t.CREATED_DATE, turn.createdAt())
                .returning(t.TURN_SEQ)
                .fetchOne(t.TURN_SEQ);
        var c = TB_AI_CONVERSATION;
        dsl.update(c)
                .set(c.TURN_COUNT, c.TURN_COUNT.plus(1))
                .set(c.UPDATED_DATE, turn.createdAt())
                .where(c.CONVERSATION_SEQ.eq(conversationSeq))
                .execute();
        return turn.withSeq(turnSeq);
    }

    /** 주인의 대화만 — 남의 대화는 없는 것과 같다 */
    public Optional<Conversation> find(long conversationSeq, int userSeq) {
        var c = TB_AI_CONVERSATION;
        return dsl.selectFrom(c)
                .where(c.CONVERSATION_SEQ.eq(conversationSeq).and(c.USER_SEQ.eq(userSeq)))
                .fetchOptional(this::toConversation);
    }

    /** 최근 순 — cursor 가 있으면 그 다음부터 */
    public List<Conversation> findPage(int userSeq, ConversationCursor cursor, int size) {
        var c = TB_AI_CONVERSATION;
        Condition where = c.USER_SEQ.eq(userSeq);
        if (cursor != null) {
            where = where.and(
                    DSL.row(c.UPDATED_DATE, c.CONVERSATION_SEQ).lt(cursor.updatedAt(), cursor.conversationSeq()));
        }
        return dsl.selectFrom(c)
                .where(where)
                .orderBy(c.UPDATED_DATE.desc(), c.CONVERSATION_SEQ.desc())
                .limit(size)
                .fetch(this::toConversation);
    }

    /** 오래된 것부터 */
    public List<Turn> findTurns(long conversationSeq) {
        var t = TB_AI_TURN;
        return dsl.selectFrom(t)
                .where(t.CONVERSATION_SEQ.eq(conversationSeq))
                .orderBy(t.TURN_SEQ)
                .fetch(this::toTurn);
    }

    /** 최근 limit 턴, 오래된 것부터 */
    public List<Turn> findRecentTurns(long conversationSeq, int limit) {
        var t = TB_AI_TURN;
        return dsl.selectFrom(t)
                .where(t.CONVERSATION_SEQ.eq(conversationSeq))
                .orderBy(t.TURN_SEQ.desc())
                .limit(limit)
                .fetch(this::toTurn)
                .reversed();
    }

    public boolean delete(long conversationSeq, int userSeq) {
        var c = TB_AI_CONVERSATION;
        return dsl.deleteFrom(c)
                        .where(c.CONVERSATION_SEQ.eq(conversationSeq).and(c.USER_SEQ.eq(userSeq)))
                        .execute()
                > 0;
    }

    public int deleteByUsers(Collection<Integer> userSeqs) {
        if (userSeqs.isEmpty()) {
            return 0;
        }
        return dsl.deleteFrom(TB_AI_CONVERSATION)
                .where(TB_AI_CONVERSATION.USER_SEQ.in(userSeqs))
                .execute();
    }

    /** 마지막 턴이 before 보다 오래된 대화 */
    public int deleteUpdatedBefore(Instant before) {
        return dsl.deleteFrom(TB_AI_CONVERSATION)
                .where(TB_AI_CONVERSATION.UPDATED_DATE.lt(before))
                .execute();
    }

    private JSONB json(Object value) {
        return JSONB.valueOf(jsonMapper.writeValueAsString(value));
    }

    private Conversation toConversation(Record r) {
        var c = TB_AI_CONVERSATION;
        return new Conversation(
                r.get(c.CONVERSATION_SEQ),
                r.get(c.USER_SEQ),
                r.get(c.TENANT_SEQ),
                r.get(c.TITLE),
                jsonMapper.readValue(r.get(c.SCOPE).data(), SCOPE),
                r.get(c.TURN_COUNT),
                r.get(c.CREATED_DATE),
                r.get(c.UPDATED_DATE));
    }

    private Turn toTurn(Record r) {
        var t = TB_AI_TURN;
        JSONB criteria = r.get(t.CRITERIA);
        return new Turn(
                r.get(t.TURN_SEQ),
                r.get(t.QUESTION),
                r.get(t.SEARCH_QUESTION),
                QaStatus.valueOf(r.get(t.STATUS)),
                r.get(t.ANSWER),
                jsonMapper.readValue(r.get(t.SOURCES).data(), SOURCES),
                r.get(t.MODEL),
                criteria == null ? null : jsonMapper.readValue(criteria.data(), FileSearchCriteria.class),
                jsonMapper.readValue(r.get(t.FILES).data(), FILES),
                r.get(t.CREATED_DATE));
    }
}
