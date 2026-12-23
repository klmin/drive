package com.stowbase.common.outbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.stowbase.common.outbox.model.OutboxEvent;
import com.stowbase.common.outbox.model.OutboxMessage;
import com.stowbase.common.outbox.properties.OutboxProperty;
import com.stowbase.common.outbox.publisher.OutboxPublisher;
import com.stowbase.common.outbox.repository.OutboxRepository;
import com.stowbase.common.outbox.service.OutboxRelay;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

class OutboxRelayTest {

    private final InMemoryOutbox outbox = new InMemoryOutbox();
    private final RecordingPublisher publisher = new RecordingPublisher();
    private final OutboxRelay relay = new OutboxRelay(
            outbox,
            publisher,
            new OutboxProperty(
                    Duration.ofSeconds(1), 2, Duration.ofSeconds(10), Duration.ofSeconds(1), Duration.ofDays(3)),
            new TransactionTemplate(new NoopTransactionManager()),
            new SimpleMeterRegistry());

    @Test
    void 미발행_행을_묶음_단위로_순서대로_모두_발행하고_표시한다() {
        outbox.insertAll(
                List.of(OutboxEvent.contentChanged(7, 1), OutboxEvent.renamed(7, 1), OutboxEvent.trashed(7, 2)),
                Instant.now());

        int published = relay.relayDue();

        assertThat(published).isEqualTo(3);
        assertThat(publisher.batches).hasSize(2); // 2 + 1
        assertThat(publisher.batches.stream().flatMap(List::stream).map(OutboxMessage::outboxSeq))
                .containsExactly(1L, 2L, 3L);
        assertThat(outbox.countUnpublished()).isZero();
        assertThat(relay.relayDue()).isZero(); // 다시 돌려도 보낼 것이 없다
    }

    @Test
    void 발행이_실패하면_표시하지_않아_다음_실행에서_다시_보낸다() {
        outbox.insertAll(List.of(OutboxEvent.contentChanged(7, 1)), Instant.now());
        publisher.failNext = true;

        assertThatThrownBy(relay::relayDue).isInstanceOf(IllegalStateException.class);
        assertThat(outbox.countUnpublished()).isEqualTo(1);

        assertThat(relay.relayDue()).isEqualTo(1);
        assertThat(outbox.countUnpublished()).isZero();
    }

    @Test
    void 메시지_payload_를_읽는다() {
        OutboxMessage moved = InMemoryOutbox.message(1, OutboxEvent.moved(9, 5, 7));
        OutboxMessage purged = InMemoryOutbox.message(2, OutboxEvent.purged(9, 5, List.of(5L, 6L)));
        OutboxMessage trashed = InMemoryOutbox.message(3, OutboxEvent.trashed(9, 5));

        assertThat(moved.intPayload(OutboxEvent.FROM_USER_SEQ)).isEqualTo(7);
        assertThat(moved.key()).isEqualTo("5");
        assertThat(purged.seqList(OutboxEvent.RESOURCE_SEQS)).containsExactly(5L, 6L);
        assertThat(trashed.seqList(OutboxEvent.RESOURCE_SEQS)).containsExactly(5L);
    }

    static final class InMemoryOutbox implements OutboxRepository {

        private final TreeMap<Long, OutboxMessage> rows = new TreeMap<>();
        private final TreeMap<Long, Instant> published = new TreeMap<>();
        private long seq;

        static OutboxMessage message(long seq, OutboxEvent e) {
            return new OutboxMessage(
                    seq, e.aggregateType(), e.aggregateSeq(), e.userSeq(), e.eventType(), e.payload(), Instant.EPOCH);
        }

        @Override
        public void insertAll(Collection<OutboxEvent> events, Instant now) {
            events.forEach(e -> rows.put(++seq, message(seq, e)));
        }

        @Override
        public List<OutboxMessage> findUnpublished(int limit) {
            return rows.values().stream()
                    .filter(m -> !published.containsKey(m.outboxSeq()))
                    .limit(limit)
                    .toList();
        }

        @Override
        public int markPublished(Collection<Long> outboxSeqs, Instant now) {
            outboxSeqs.forEach(s -> published.put(s, now));
            return outboxSeqs.size();
        }

        @Override
        public int deletePublishedBefore(Instant threshold, int limit) {
            return 0;
        }

        @Override
        public long countUnpublished() {
            return rows.size() - published.size();
        }
    }

    static final class RecordingPublisher implements OutboxPublisher {

        final List<List<OutboxMessage>> batches = new ArrayList<>();
        boolean failNext;

        @Override
        public void publish(List<OutboxMessage> messages) {
            if (failNext) {
                failNext = false;
                throw new IllegalStateException("broker down");
            }
            batches.add(messages);
        }
    }

    static final class NoopTransactionManager extends AbstractPlatformTransactionManager {

        @Override
        protected Object doGetTransaction() {
            return new Object();
        }

        @Override
        protected void doBegin(Object transaction, org.springframework.transaction.TransactionDefinition definition) {}

        @Override
        protected void doCommit(DefaultTransactionStatus status) {}

        @Override
        protected void doRollback(DefaultTransactionStatus status) {}
    }
}
