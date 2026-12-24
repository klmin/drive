package com.stowbase.content.docai.assistant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import com.stowbase.common.RepositoryTest;
import com.stowbase.common.StowbaseFixtures;
import com.stowbase.common.search.enums.SortOrder;
import com.stowbase.content.docai.assistant.search.FileHit;
import com.stowbase.content.docai.assistant.search.FileSearchCriteria;
import com.stowbase.content.docai.assistant.search.FileSearchCriteria.Owner;
import com.stowbase.content.docai.assistant.search.Period;
import com.stowbase.content.docai.llm.LlmUsage;
import com.stowbase.content.docai.qa.QaSource;
import com.stowbase.content.docai.qa.QaStatus;
import com.stowbase.drive.partition.PartitionKey;
import com.stowbase.drive.resource.enums.FileType;
import com.stowbase.drive.resource.enums.ResourceSortField;
import com.stowbase.drive.resource.enums.ResourceType;
import com.stowbase.identity.user.enums.RoleType;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

@DisplayName("AssistantConversationRepository — PostgreSQL Testcontainers")
class AssistantConversationRepositoryTest extends RepositoryTest {

    private static final Instant T0 = Instant.parse("2026-12-01T00:00:00Z");

    @Autowired
    private AssistantConversationRepository repository;

    @Autowired
    private JdbcTemplate jdbc;

    private int me;
    private int other;

    @BeforeEach
    void setUp() {
        me = StowbaseFixtures.of(jdbc).user(StowbaseFixtures.DEFAULT_TENANT, RoleType.USER, "assistant-me");
        other = StowbaseFixtures.of(jdbc).user(StowbaseFixtures.DEFAULT_TENANT, RoleType.USER, "assistant-other");
    }

    @Test
    void 범위_리소스는_살아_있는_것만_이름과_폴더_여부를_가져온다() {
        var fixtures = StowbaseFixtures.of(jdbc);
        long folder = fixtures.folder(me, null, "영업팀");
        long file = fixtures.file(other, null, "계약서.pdf");
        long trashed = fixtures.file(me, null, "버린.txt");
        jdbc.update("UPDATE tb_resource SET is_delete = 'Y' WHERE user_seq = ? AND resource_seq = ?", me, trashed);

        var items = repository.findScopeItems(List.of(
                new PartitionKey(me, folder),
                new PartitionKey(other, file),
                new PartitionKey(me, trashed),
                new PartitionKey(me, file))); // 소유자가 다르면 다른 리소스

        assertThat(items)
                .containsExactlyInAnyOrder(
                        new ScopeItem(me, folder, "영업팀", true), new ScopeItem(other, file, "계약서.pdf", false));
    }

    private static Turn answered(
            String question,
            String searchQuestion,
            QaStatus status,
            String answer,
            List<QaSource> sources,
            String model,
            Instant at) {
        return new Turn(0, question, searchQuestion, status, answer, sources, model, null, List.of(), at);
    }

    @Test
    void 턴을_쓰면_대화의_턴_수와_마지막_시각이_오르고_출처가_그대로_돌아온다() {
        var scope = List.of(new ScopeItem(me, 10, "영업팀", true));
        long seq = repository.insertConversation(me, StowbaseFixtures.DEFAULT_TENANT, "첫 질문", scope, T0);
        var source = new QaSource(1, other, 20, "a.pdf", 3, "앞부분");

        repository.insertTurn(
                seq,
                answered("첫 질문", "첫 질문", QaStatus.ANSWERED, "답 [1]", List.of(source), "m", T0.plusSeconds(1)),
                new LlmUsage(10, 5));
        repository.insertTurn(
                seq,
                answered("그거?", "A 납기?", QaStatus.NO_SOURCES, null, List.of(), null, T0.plusSeconds(2)),
                LlmUsage.NONE);

        Conversation c = repository.find(seq, me).orElseThrow();
        assertThat(c.scope()).isEqualTo(scope);
        assertThat(c.turnCount()).isEqualTo(2);
        assertThat(c.updatedAt()).isEqualTo(T0.plusSeconds(2));
        assertThat(repository.findTurns(seq)).extracting(Turn::question).containsExactly("첫 질문", "그거?");
        assertThat(repository.findTurns(seq).getFirst().sources()).containsExactly(source);
        assertThat(repository.findRecentTurns(seq, 1))
                .extracting(Turn::searchQuestion, Turn::status)
                .containsExactly(tuple("A 납기?", QaStatus.NO_SOURCES));
        assertThat(jdbc.queryForObject(
                        "SELECT input_tokens FROM tb_ai_turn WHERE conversation_seq = ? ORDER BY turn_seq LIMIT 1",
                        Integer.class,
                        seq))
                .isEqualTo(10);
    }

    @Test
    void 찾기_턴의_조건과_결과가_그대로_돌아온다() {
        long seq = repository.insertConversation(me, StowbaseFixtures.DEFAULT_TENANT, "견적서", List.of(), T0);
        var criteria = new FileSearchCriteria(
                "견적서",
                FileType.PDF,
                null,
                "김철수",
                List.of(new Owner("cs.kim@acme.com", "김철수")),
                Period.LAST_MONTH,
                LocalDate.of(2026, 11, 1),
                LocalDate.of(2026, 11, 30),
                ResourceSortField.UPDATE,
                SortOrder.DESC);
        var hit = new FileHit(other, 20, "견적서.pdf", ResourceType.FILE, "pdf", "김철수", 1234L, T0, "<em>견적서</em>");

        Turn saved = repository.insertTurn(
                seq,
                new Turn(0, "견적서 찾아줘", "견적서", QaStatus.FILES, null, List.of(), "router", criteria, List.of(hit), T0),
                new LlmUsage(90, 20));

        assertThat(saved.turnSeq()).isPositive();
        assertThat(repository.findTurns(seq)).singleElement().isEqualTo(saved);
    }

    @Test
    void 남의_대화는_찾지도_지우지도_못한다() {
        long seq = repository.insertConversation(other, StowbaseFixtures.DEFAULT_TENANT, "남의 것", List.of(), T0);

        assertThat(repository.find(seq, me)).isEmpty();
        assertThat(repository.delete(seq, me)).isFalse();
        assertThat(repository.find(seq, other)).isPresent();
    }

    @Test
    void 목록은_마지막_턴_순이고_커서로_이어진다() {
        long a = repository.insertConversation(me, null, "a", List.of(), T0);
        long b = repository.insertConversation(me, null, "b", List.of(), T0.plusSeconds(10));
        long c = repository.insertConversation(me, null, "c", List.of(), T0.plusSeconds(10)); // b 와 같은 시각 — seq 로 가른다
        repository.insertConversation(other, null, "남의 것", List.of(), T0.plusSeconds(20));
        repository.insertTurn(
                a,
                answered("q", "q", QaStatus.NO_SOURCES, null, List.of(), null, T0.plusSeconds(30)),
                LlmUsage.NONE); // a 를 다시 썼다

        var first = repository.findPage(me, null, 2);
        assertThat(first).extracting(Conversation::conversationSeq).containsExactly(a, c);
        var last = first.getLast();
        var second = repository.findPage(me, new ConversationCursor(last.updatedAt(), last.conversationSeq()), 2);
        assertThat(second).extracting(Conversation::conversationSeq).containsExactly(b);
    }

    @Test
    void 사용자_삭제와_보존_기간_정리는_턴까지_지운다() {
        Instant now = Instant.now().truncatedTo(ChronoUnit.MILLIS);
        long old = repository.insertConversation(me, null, "old", List.of(), now.minus(100, ChronoUnit.DAYS));
        repository.insertTurn(
                old,
                answered("q", "q", QaStatus.NO_SOURCES, null, List.of(), null, now.minus(91, ChronoUnit.DAYS)),
                LlmUsage.NONE);
        long recent = repository.insertConversation(me, null, "recent", List.of(), now);
        long others = repository.insertConversation(other, null, "other", List.of(), now);
        repository.insertTurn(
                others, answered("q", "q", QaStatus.NO_SOURCES, null, List.of(), null, now), LlmUsage.NONE);

        assertThat(repository.deleteUpdatedBefore(now.minus(90, ChronoUnit.DAYS)))
                .isEqualTo(1);
        assertThat(repository.find(old, me)).isEmpty();
        assertThat(repository.find(recent, me)).isPresent();

        assertThat(repository.deleteByUsers(List.of(other))).isEqualTo(1);
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM tb_ai_turn WHERE conversation_seq IN (?, ?)", Long.class, old, others))
                .isZero();
        assertThat(repository.find(recent, me)).isPresent();
    }
}
