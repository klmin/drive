package com.thinkfree.drive.outbox.model;

/** outbox 이벤트 대상 종류 — aggregate_seq 가 무엇의 seq 인지 */
public enum AggregateType {
    /** 파일·폴더(resource_seq) */
    RESOURCE,
    /** 사용자(user_seq) — 계정 영구 삭제처럼 사용자 단위로 한 번에 끝나는 이벤트 */
    USER,
    /** 보낼 메일(mail_seq) */
    MAIL
}
