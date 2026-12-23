package com.thinkfree.drive.outbox.model;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** outbox 이벤트 종류 — 각 이벤트가 나갈 토픽을 함께 정한다 */
@Getter
@RequiredArgsConstructor
public enum OutboxEventType {
    /** 내용이 바뀜(신규 업로드·새 버전·덮어쓰기·버전 복원) — 추출 대상 */
    CONTENT_CHANGED(OutboxTopics.RESOURCE_CONTENT),
    RENAMED(OutboxTopics.RESOURCE_METADATA),
    /** 위치·소유자 변경. payload.fromUserSeq = 이동 전 소유자 */
    MOVED(OutboxTopics.RESOURCE_METADATA),
    TRASHED(OutboxTopics.RESOURCE_METADATA),
    RESTORED(OutboxTopics.RESOURCE_METADATA),
    /** 영구 삭제. payload.resourceSeqs = 함께 지워진 리소스(폴더면 하위 포함) */
    PURGED(OutboxTopics.RESOURCE_METADATA),
    /** 본문 추출 완료 — 색인 대상. payload.reindex = 같은 내용이라도 다시 색인(복원) */
    EXTRACTED(OutboxTopics.DOCUMENT_EXTRACTED),
    /** 업로드로 사용량이 바뀜 — 용량 경고 대상. payload.actorUserSeq = 올린 사람 */
    QUOTA_USED(OutboxTopics.USER_QUOTA),
    /** 보낼 메일이 있음 — 내용은 싣지 않는다(tb_mail 에 암호문으로) */
    MAIL_REQUESTED(OutboxTopics.MAIL),
    /** 썸네일이 없는 파일을 봄 — 만들기 대상 */
    THUMBNAIL_REQUESTED(OutboxTopics.THUMBNAIL);

    private final String topic;
}
