-- tb_mail — 보낼 메일(docs/design/mail-queue.md)
--   메일을 부른 변경과 같은 트랜잭션에 넣고, outbox·Kafka 에는 신호(mail_seq)만 싣는다. 워커가 테넌트·종류별로 꺼내 보낸다. 수신자 한 명에 한 행.
--   payload 에는 초기 비밀번호·재설정 토큰이 있어 암호문(AES-GCM)으로만 두고, 끝나면(SENT·FAILED) 바로 비운다.
--   전역 대기열이라 파티션 없음. 끝난 행은 보관 기간 뒤 정리 배치가 지운다.
CREATE TABLE tb_mail (
  mail_seq      bigint       GENERATED ALWAYS AS IDENTITY,
  tenant_seq    integer      NOT NULL,
  mail_type     varchar(30)  NOT NULL,
  payload       text         DEFAULT NULL,
  status        varchar(20)  NOT NULL,
  attempt       integer      NOT NULL DEFAULT 0,
  next_attempt_date timestamptz  NOT NULL,
  expire_date   timestamptz  NOT NULL,
  fail_reason   varchar(500) DEFAULT NULL,
  register_date timestamptz  NOT NULL,
  update_date   timestamptz  NOT NULL,
  PRIMARY KEY (mail_seq),
  CONSTRAINT ck_mail_payload CHECK ((status = 'PENDING') = (payload IS NOT NULL))
);
CREATE INDEX idx_mail_pending ON tb_mail (tenant_seq, mail_type, next_attempt_date, mail_seq) WHERE status = 'PENDING';
CREATE INDEX idx_mail_register_date ON tb_mail (register_date);
COMMENT ON TABLE  tb_mail               IS '메일 발송 대기열 — 수신자 한 명에 한 행';
COMMENT ON COLUMN tb_mail.mail_seq      IS '메일 seq';
COMMENT ON COLUMN tb_mail.tenant_seq    IS '보내는 테넌트 — 이 테넌트의 SMTP 설정으로 보낸다';
COMMENT ON COLUMN tb_mail.mail_type     IS '메일 종류(SHARE_TARGET_ADDED, PASSWORD_RESET, USER_REGISTERED)';
COMMENT ON COLUMN tb_mail.payload       IS '수신자·본문 값(JSON)의 암호문. 끝나면 NULL';
COMMENT ON COLUMN tb_mail.status        IS 'PENDING / SENT / FAILED';
COMMENT ON COLUMN tb_mail.attempt       IS '발송 시도 횟수';
COMMENT ON COLUMN tb_mail.next_attempt_date IS '이 시각부터 꺼낼 수 있다 — 꺼내면 임대 시간만큼, 실패하면 재시도 간격만큼 미룬다';
COMMENT ON COLUMN tb_mail.expire_date   IS '이 시각이 지나면 보내지 않는다';
COMMENT ON COLUMN tb_mail.fail_reason   IS '마지막 실패 사유(예외 종류·SMTP 코드 — 수신자·본문은 남기지 않는다)';
COMMENT ON COLUMN tb_mail.register_date IS '등록 시각';
COMMENT ON COLUMN tb_mail.update_date   IS '상태 변경 시각';
COMMENT ON COLUMN tb_outbox_event.aggregate_type IS '대상 종류(RESOURCE, USER, MAIL)';
COMMENT ON COLUMN tb_outbox_event.user_seq       IS '드라이브 소유자 seq(MAIL 은 0)';
COMMENT ON COLUMN tb_outbox_event.event_type     IS '이벤트(CONTENT_CHANGED, RENAMED, MOVED, TRASHED, RESTORED, PURGED, EXTRACTED, QUOTA_USED, MAIL_REQUESTED)';
