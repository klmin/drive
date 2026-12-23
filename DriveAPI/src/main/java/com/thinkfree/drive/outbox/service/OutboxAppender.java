package com.thinkfree.drive.outbox.service;

import com.thinkfree.drive.outbox.OutboxActivation;
import com.thinkfree.drive.outbox.model.OutboxEvent;
import com.thinkfree.drive.outbox.repository.OutboxRepository;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 도메인 변경과 같은 트랜잭션에 이벤트를 쌓는다 — 커밋되면 둘 다, 롤백되면 둘 다 없다(이중 쓰기 문제 없음).
 * 트랜잭션 밖에서 부르면 실패한다(MANDATORY): 변경 없이 이벤트만 나가는 일을 막는다.
 * 이벤트를 쓰는 기능이 모두 꺼져 있으면({@link OutboxActivation}) 아무것도 하지 않는다 — 호출부는 켜짐 여부를 모른다.
 */
@Component
public class OutboxAppender {

    private final OutboxRepository outboxRepository;
    private final boolean enabled;

    public OutboxAppender(
            OutboxRepository outboxRepository, @Value("#{" + OutboxActivation.EXPRESSION + "}") boolean enabled) {
        this.outboxRepository = outboxRepository;
        this.enabled = enabled;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void append(OutboxEvent event) {
        appendAll(List.of(event));
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void appendAll(Collection<OutboxEvent> events) {
        if (!enabled || events.isEmpty()) {
            return;
        }
        outboxRepository.insertAll(events, Instant.now());
    }
}
