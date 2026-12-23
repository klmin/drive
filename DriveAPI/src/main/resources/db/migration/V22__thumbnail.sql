-- tb_thumbnail — 썸네일 상태(docs/design/thumbnail.md)
--   내용(스토리지 key) 단위 — 새 버전을 올리면 key 가 바뀌므로 옛 썸네일이 새 내용에 보이지 않는다.
--   행이 없는 key = 아직 만들지 않음(도입 전 파일 포함). 처음 볼 때 만든다. 원본을 지우면 행과 썸네일 객체도 지운다.
CREATE TABLE tb_thumbnail (
  storage_key  varchar(255) NOT NULL PRIMARY KEY,
  status       varchar(20)  NOT NULL,
  attempt      integer      NOT NULL DEFAULT 0,
  claimed_until timestamptz  DEFAULT NULL,
  fail_reason  varchar(100) DEFAULT NULL,
  request_date timestamptz  NOT NULL,
  update_date  timestamptz  NOT NULL
);
COMMENT ON TABLE  tb_thumbnail              IS '썸네일 상태 — 내용(스토리지 key) 단위';
COMMENT ON COLUMN tb_thumbnail.storage_key  IS '원본의 스토리지 key. 썸네일 객체는 thumbnail/{storage_key}';
COMMENT ON COLUMN tb_thumbnail.status       IS 'PENDING / READY / UNAVAILABLE(만들 수 없는 내용)';
COMMENT ON COLUMN tb_thumbnail.attempt      IS '끝을 보지 못한 시도 수 — 만들다 죽기를 되풀이하는 파일을 멈춘다';
COMMENT ON COLUMN tb_thumbnail.claimed_until IS '이 시각까지 한 워커가 만드는 중 — 다른 워커는 건너뛴다';
COMMENT ON COLUMN tb_thumbnail.fail_reason  IS '만들 수 없는 이유(예외 종류)';
COMMENT ON COLUMN tb_thumbnail.request_date IS '마지막으로 만들기를 요청한 시각 — 너무 오래 PENDING 이면 다시 요청한다';
COMMENT ON COLUMN tb_thumbnail.update_date  IS '상태 변경 시각';
COMMENT ON COLUMN tb_outbox_event.event_type IS '이벤트(CONTENT_CHANGED, RENAMED, MOVED, TRASHED, RESTORED, PURGED, EXTRACTED, QUOTA_USED, MAIL_REQUESTED, THUMBNAIL_REQUESTED)';
