package com.thinkfree.drive.outbox;

/**
 * outbox(이벤트 버스)를 켜는 조건 — 이벤트를 소비하는 기능 중 하나라도 켜져 있으면. 기능을 더하면 여기에 잇는다.
 * 조건(@ConditionalOnExpression)과 값(@Value("#{…}"))에 같은 식을 쓴다 — 설정 파일의 자리표시자는 'or' 를 못 쓴다.
 */
public final class OutboxActivation {

    public static final String EXPRESSION = "${drive.document.enabled:false} or ${drive.malware.enabled:false}";

    private OutboxActivation() {
    }
}
