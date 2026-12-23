package com.thinkfree.drive.outbox.publisher;

import com.thinkfree.drive.outbox.model.OutboxMessage;

import java.util.List;

/**
 * outbox 메시지 발행 포트 — 구현은 Kafka. 설치처에서 Kafka 없이 돌릴 DB 폴링 구현도 같은 포트로 둘 수 있다.
 * 묶음 전체가 브로커에 기록됐을 때만 정상 반환한다(하나라도 실패하면 예외 → relay 가 묶음을 다시 보낸다, at-least-once).
 */
public interface OutboxPublisher {

    void publish(List<OutboxMessage> messages);
}
