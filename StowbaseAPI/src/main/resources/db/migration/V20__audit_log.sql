-- tb_audit_log — 감사 로그(governance.audit.enabled=false 일 때의 저장소)
--   변경 작업의 기록은 그 작업과 같은 트랜잭션에 넣고, 실패·조회 기록은 따로 커밋한다.
--   누가 언제 했는지를 그때의 값으로 남긴다 — 사용자·파일이 지워져도 남아야 해서 외래 키를 두지 않는다.
--   보관 기간이 지난 행은 정리 배치가 지운다(drive.audit-log.retention).
CREATE TABLE tb_audit_log (
  audit_log_seq  bigint      GENERATED ALWAYS AS IDENTITY,
  tenant_seq     integer     DEFAULT NULL,
  tenant_name    text        DEFAULT NULL,
  occurred_date  timestamptz NOT NULL,
  event_type     varchar(50) NOT NULL,
  event_category varchar(30) DEFAULT NULL,
  actor_type     varchar(20) DEFAULT NULL,
  actor_id       text        DEFAULT NULL,
  actor_name     text        DEFAULT NULL,
  actor_email    text        DEFAULT NULL,
  object_type    varchar(20) DEFAULT NULL,
  object_id      text        DEFAULT NULL,
  object_name    text        DEFAULT NULL,
  object_email   text        DEFAULT NULL,
  object_path    text        DEFAULT NULL,
  outcome_status varchar(20) NOT NULL,
  channel        varchar(20) DEFAULT NULL,
  client_ip      text        DEFAULT NULL,
  change         jsonb       DEFAULT NULL,
  targets        jsonb       DEFAULT NULL,
  PRIMARY KEY (audit_log_seq)
);
CREATE INDEX idx_audit_log_tenant_occurred ON tb_audit_log (tenant_seq, occurred_date DESC, audit_log_seq DESC);
CREATE INDEX idx_audit_log_occurred ON tb_audit_log (occurred_date);
COMMENT ON TABLE  tb_audit_log                IS '감사 로그 — 이벤트 한 건에 한 행';
COMMENT ON COLUMN tb_audit_log.audit_log_seq  IS '감사 로그 seq';
COMMENT ON COLUMN tb_audit_log.tenant_seq     IS '이벤트가 일어난 테넌트. 테넌트를 알 수 없으면 NULL(테넌트 관리자에게 보이지 않는다)';
COMMENT ON COLUMN tb_audit_log.tenant_name    IS '그때의 테넌트 이름';
COMMENT ON COLUMN tb_audit_log.occurred_date  IS '발생 시각';
COMMENT ON COLUMN tb_audit_log.event_type     IS '이벤트 종류(AuditEventType) — 로그인 성공·실패는 LOGIN 하나';
COMMENT ON COLUMN tb_audit_log.event_category IS '분류(LOGIN, FILE_FOLDER, SHARE, USER_MANAGEMENT, SETTING)';
COMMENT ON COLUMN tb_audit_log.actor_type     IS '행위자 유형';
COMMENT ON COLUMN tb_audit_log.actor_id       IS '행위자 user_seq';
COMMENT ON COLUMN tb_audit_log.actor_name     IS '행위자 이름';
COMMENT ON COLUMN tb_audit_log.actor_email    IS '행위자 user_id';
COMMENT ON COLUMN tb_audit_log.object_type    IS '대상 유형(FILE, FOLDER, USER, SETTING)';
COMMENT ON COLUMN tb_audit_log.object_id      IS '대상 seq';
COMMENT ON COLUMN tb_audit_log.object_name    IS '대상 이름';
COMMENT ON COLUMN tb_audit_log.object_email   IS '대상 계정의 user_id';
COMMENT ON COLUMN tb_audit_log.object_path    IS '대상 경로';
COMMENT ON COLUMN tb_audit_log.outcome_status IS '결과(SUCCESS, FAIL)';
COMMENT ON COLUMN tb_audit_log.channel        IS '유입 경로(WEB, API, MCP, SYSTEM)';
COMMENT ON COLUMN tb_audit_log.client_ip      IS '요청 IP';
COMMENT ON COLUMN tb_audit_log.change         IS '변경 전후 {before, after}';
COMMENT ON COLUMN tb_audit_log.targets        IS '공유 대상 목록';
