-- 최소 사양 측정용 데이터 — 사용자 1,000명(perf0001@perf.test … perf1000@perf.test, 비밀번호 PerfUser!2345)
-- 리소스는 03-resources.sql, 이 파일은 사용자·역할(앞)과 즐겨찾기·최근·공유(뒤, :phase=social)
-- psql -v phase=users | social
SET client_min_messages = warning;
CREATE EXTENSION IF NOT EXISTS pgcrypto;

\if :{?phase}
\else
  \set phase users
\endif

SELECT :'phase' = 'users' AS is_users \gset
\if :is_users
-- 사용자 1,000명 (bcrypt 한 번 계산해 공유 — 로그인 검증 비용은 사용자마다 같다)
WITH h AS (SELECT '{bcrypt}' || crypt('PerfUser!2345', gen_salt('bf', 10)) AS pw)
INSERT INTO tb_user (tenant_seq, user_id, enc_pwd, user_name, total_quota_byte, register_user_seq, update_user_seq)
SELECT 1, 'perf' || lpad(g::text, 4, '0') || '@perf.test', h.pw, 'perf' || lpad(g::text, 4, '0'), 10 * 1024::bigint ^ 3, 2, 2
FROM generate_series(1, 1000) g, h
ORDER BY g;

INSERT INTO tb_user_role (user_seq, role_type, register_user_seq)
SELECT user_seq, 'USER', 2 FROM tb_user WHERE user_id LIKE 'perf%@perf.test';

SELECT count(*) AS perf_users FROM tb_user WHERE user_id LIKE 'perf%@perf.test';
\else
-- 사용자마다 즐겨찾기 5(루트 파일 3 + 폴더 2)·최근 문서 10(루트 파일)·공유 2건(폴더 1·파일 1, 다음 5명에게 보기·다운로드)
CREATE TEMP TABLE u AS
SELECT user_seq, row_number() OVER (ORDER BY user_seq) AS n FROM tb_user WHERE user_id LIKE 'perf%@perf.test';
CREATE TEMP TABLE rf AS   -- 루트 파일 순번
SELECT r.user_seq, r.resource_seq, row_number() OVER (PARTITION BY r.user_seq ORDER BY r.resource_seq) AS k
FROM tb_resource r JOIN u USING (user_seq) WHERE r.resource_type = 'FILE' AND r.parent_folder_seq IS NULL;
CREATE TEMP TABLE rd AS   -- 루트 폴더 순번(대용량폴더 제외)
SELECT r.user_seq, r.resource_seq, row_number() OVER (PARTITION BY r.user_seq ORDER BY r.resource_seq) AS k
FROM tb_resource r JOIN u USING (user_seq) WHERE r.resource_type = 'FOLDER' AND r.parent_folder_seq IS NULL AND r.resource_name <> '대용량폴더';

INSERT INTO tb_starred (user_seq, resource_seq, shared_by_user_seq, register_user_seq)
SELECT user_seq, resource_seq, user_seq, user_seq FROM rf WHERE k <= 3
UNION ALL SELECT user_seq, resource_seq, user_seq, user_seq FROM rd WHERE k <= 2;

INSERT INTO tb_recent (user_seq, resource_seq, shared_by_user_seq, register_user_seq, update_date)
SELECT user_seq, resource_seq, user_seq, user_seq, now() - (k || ' minutes')::interval FROM rf WHERE k <= 10;

CREATE TEMP TABLE s AS
WITH ins AS (
  INSERT INTO tb_share (user_seq, resource_seq, share_type, can_view, can_edit, can_download, can_upload, can_delete, can_share, register_user_seq)
  SELECT user_seq, resource_seq, 'SPECIFIC_USERS', 'Y', 'N', 'Y', 'N', 'N', 'N', user_seq
  FROM (SELECT user_seq, resource_seq FROM rf WHERE k = 1 UNION ALL SELECT user_seq, resource_seq FROM rd WHERE k = 1) x
  RETURNING share_seq, user_seq, resource_seq)
SELECT * FROM ins;

INSERT INTO tb_share_target (user_seq, share_seq, resource_seq, shared_by_user_seq, share_date, can_view, can_download, register_user_seq)
SELECT t.user_seq, s.share_seq, s.resource_seq, s.user_seq, now(), 'Y', 'Y', s.user_seq
FROM s JOIN u o ON o.user_seq = s.user_seq
CROSS JOIN generate_series(1, 5) d
JOIN u t ON t.n = ((o.n - 1 + d) % 1000) + 1;

ANALYZE tb_starred; ANALYZE tb_recent; ANALYZE tb_share; ANALYZE tb_share_target;
SELECT (SELECT count(*) FROM tb_starred) starred, (SELECT count(*) FROM tb_recent) recent,
       (SELECT count(*) FROM tb_share) shares, (SELECT count(*) FROM tb_share_target) share_targets;
\endif
