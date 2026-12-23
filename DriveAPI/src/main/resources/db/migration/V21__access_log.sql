-- 접속 기록(로그인·로그아웃·비밀번호 변경)을 감사 로그(tb_audit_log) 하나로 모은다.
--   첫 로그인·비밀번호 변경 여부와 최근 로그인은 tb_user 에 둔다 — 보관 기간이 지나 기록이 지워져도 판단이 달라지지 않는다.
ALTER TABLE tb_user ADD COLUMN last_login_date timestamptz DEFAULT NULL;
ALTER TABLE tb_user ADD COLUMN password_change_date timestamptz DEFAULT NULL;
COMMENT ON COLUMN tb_user.last_login_date      IS '최근 로그인 시각 — NULL 이면 로그인한 적 없음';
COMMENT ON COLUMN tb_user.password_change_date IS '최근 비밀번호 변경 시각 — NULL 이면 처음 받은 비밀번호 그대로(로그인 때 변경을 권한다)';

UPDATE tb_user u
   SET last_login_date      = l.last_login_date,
       password_change_date = l.password_change_date
  FROM (SELECT user_seq,
               max(register_date) FILTER (WHERE activity_type = 'LOGIN')           AS last_login_date,
               max(register_date) FILTER (WHERE activity_type = 'CHANGE_PASSWORD') AS password_change_date
          FROM tb_user_log
         GROUP BY user_seq) l
 WHERE u.user_seq = l.user_seq;

ALTER TABLE tb_audit_log ADD COLUMN account_seq integer DEFAULT NULL;
COMMENT ON COLUMN tb_audit_log.account_seq IS '접속 기록의 주인 user_seq — 로그인 성공·로그아웃·비밀번호 변경에만 있다. 그 계정의 접속 기록 화면이 읽는다';

-- 이미 쌓인 감사 로그. 로그인·로그아웃은 행위자, 비밀번호 변경은 대상이 주인이다
UPDATE tb_audit_log
   SET account_seq = CASE WHEN event_type IN ('LOGIN', 'LOGOUT') THEN actor_id ELSE object_id END::integer
 WHERE event_type IN ('LOGIN', 'LOGOUT', 'USER_PASSWORD_CHANGE', 'ADMIN_PASSWORD_CHANGE')
   AND outcome_status = 'SUCCESS';

CREATE INDEX idx_audit_log_account ON tb_audit_log (account_seq, audit_log_seq DESC)
 WHERE account_seq IS NOT NULL;

-- 감사 로그에 같은 기록이 없는 것만 옮긴다 — V20 뒤로는 두 곳에 함께 쌓였다(한 요청에서 따로 찍어 시각이 조금 다르다).
-- V20 만 먼저 적용한 개발 DB 에서는 옮긴 기록이 seq 로는 뒤라 접속 기록 화면에서 앞에 나온다. V20·V21 을 함께 올리면 순서가 맞다
INSERT INTO tb_audit_log (tenant_seq, tenant_name, occurred_date, event_type, event_category, actor_type,
                          actor_id, actor_name, actor_email, object_type, object_id, object_name, object_email,
                          outcome_status, client_ip, account_seq)
SELECT u.tenant_seq, t.tenant_name, l.register_date,
       CASE WHEN l.activity_type <> 'CHANGE_PASSWORD' THEN l.activity_type
            WHEN EXISTS (SELECT 1 FROM tb_user_role r WHERE r.user_seq = u.user_seq AND r.role_type = 'ADMIN')
            THEN 'ADMIN_PASSWORD_CHANGE' ELSE 'USER_PASSWORD_CHANGE' END,
       CASE WHEN l.activity_type = 'CHANGE_PASSWORD' THEN 'USER_MANAGEMENT' ELSE 'LOGIN' END,
       'HUMAN',
       -- 관리자가 바꾼 것은 누가 바꿨는지 남아 있지 않다
       CASE WHEN l.actor_type = 'USER' THEN u.user_seq::text END,
       CASE WHEN l.actor_type = 'USER' THEN u.user_name END,
       CASE WHEN l.actor_type = 'USER' THEN u.user_id END,
       CASE WHEN l.activity_type = 'CHANGE_PASSWORD' THEN 'USER' END,
       CASE WHEN l.activity_type = 'CHANGE_PASSWORD' THEN u.user_seq::text END,
       CASE WHEN l.activity_type = 'CHANGE_PASSWORD' THEN u.user_name END,
       CASE WHEN l.activity_type = 'CHANGE_PASSWORD' THEN u.user_id END,
       'SUCCESS', l.ip_address, u.user_seq
  FROM tb_user_log l
  JOIN tb_user u ON u.user_seq = l.user_seq
  LEFT JOIN tb_tenant t ON t.tenant_seq = u.tenant_seq
 WHERE NOT EXISTS (SELECT 1
                     FROM tb_audit_log a
                    WHERE a.account_seq = l.user_seq
                      AND l.activity_type = CASE WHEN a.event_type IN ('LOGIN', 'LOGOUT') THEN a.event_type ELSE 'CHANGE_PASSWORD' END
                      AND a.occurred_date BETWEEN l.register_date - interval '5 seconds' AND l.register_date + interval '5 seconds')
 ORDER BY l.register_date, l.user_log_seq;

DROP TABLE tb_user_log;
