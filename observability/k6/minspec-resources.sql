-- 리소스 대량 생성 — 사용자(perf*@perf.test)당 300개(폴더 65 + 파일 235), 헤비 유저 10명은 +2,700개(한 폴더에 파일 2,700)
-- 행 형식은 API 로 만든 샘플(02-sample.mjs)과 같게: 폴더 full_path_seq "1/2/"·full_path "a/b/", 파일 resource_save_name "{user_seq}/{resource_seq}"
-- 실제 스토리지 객체는 루트 파일(사용자당 15개)만 만든다(04-objects.sh) — 다운로드 시나리오는 루트 파일만 대상
SET client_min_messages = warning;

CREATE OR REPLACE FUNCTION pg_temp.tok() RETURNS text AS $$
  SELECT substr(translate(encode(gen_random_bytes(12), 'base64'), '+/=', 'xyz'), 1, 16)
$$ LANGUAGE sql;

CREATE OR REPLACE FUNCTION pg_temp.add_files(p_user int, p_parent bigint, p_count int, p_prefix text) RETURNS void AS $$
DECLARE
  exts text[] := ARRAY['docx','xlsx','pptx','pdf','txt','png','hwp','zip'];
  ctypes text[] := ARRAY['application/vnd.openxmlformats-officedocument.wordprocessingml.document',
                         'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
                         'application/vnd.openxmlformats-officedocument.presentationml.presentation',
                         'application/pdf','text/plain','image/png','application/x-hwp','application/zip'];
  names text[] := ARRAY['보고서','회의록','기획안','견적서','계약서','report','minutes','design','budget','사진'];
BEGIN
    INSERT INTO tb_resource (user_seq, owner_seq, latest_owner_seq, resource_type, parent_folder_seq, resource_name, original_file_name,
                             ext, content_type, size_byte, share_token, register_user_seq, register_date, update_user_seq, update_date, version_register_date)
    SELECT p_user, p_user, p_user, 'FILE', p_parent,
           nm || '.' || exts[e], nm || '.' || exts[e],
           exts[e], ctypes[e],
           CASE WHEN p_prefix = 'root' THEN 51200 ELSE (10240 + floor(random() * 1038336))::bigint END,
           pg_temp.tok(), p_user, ts, p_user, ts, ts
    FROM (SELECT g,
                 1 + (g % 8) AS e,
                 names[1 + (g % 10)] || '_' || p_prefix || '_' || lpad(g::text, 4, '0') AS nm,
                 now() - (random() * interval '365 days') AS ts
          FROM generate_series(1, p_count) g) s;
END $$ LANGUAGE plpgsql;

CREATE OR REPLACE FUNCTION pg_temp.add_folder(p_user int, p_parent bigint, p_name text, p_parent_seq_path text, p_parent_path text) RETURNS bigint AS $$
DECLARE v bigint; ts timestamptz := now() - (random() * interval '365 days');
BEGIN
  INSERT INTO tb_resource (user_seq, owner_seq, resource_type, parent_folder_seq, resource_name, original_file_name,
                           share_token, register_user_seq, register_date, update_user_seq, update_date, version_register_date)
  VALUES (p_user, p_user, 'FOLDER', p_parent, p_name, p_name, pg_temp.tok(), p_user, ts, p_user, ts, ts)
  RETURNING resource_seq INTO v;
  UPDATE tb_resource SET full_path_seq = coalesce(p_parent_seq_path, '') || v || '/', full_path = coalesce(p_parent_path, '') || p_name || '/'
  WHERE user_seq = p_user AND resource_seq = v;
  RETURN v;
END $$ LANGUAGE plpgsql;

DO $$
DECLARE
  u int; i int; j int; k int;
  f1 bigint; f2 bigint; f3 bigint; fb bigint;
  n1 text; n2 text; n3 text;
  dept text[] := ARRAY['프로젝트','영업','개발','인사','재무'];
BEGIN
  FOR u IN SELECT user_seq FROM tb_user WHERE user_id LIKE 'perf%@perf.test' ORDER BY user_seq LOOP
    PERFORM pg_temp.add_files(u, NULL, 15, 'root');
    FOR i IN 1..5 LOOP
      n1 := dept[i] || '_' || i;
      f1 := pg_temp.add_folder(u, NULL, n1, NULL, NULL);
      PERFORM pg_temp.add_files(u, f1, 8, 'l1');
      FOR j IN 1..4 LOOP
        n2 := '2026_' || lpad((i * 4 + j)::text, 2, '0');
        f2 := pg_temp.add_folder(u, f1, n2, f1 || '/', n1 || '/');
        PERFORM pg_temp.add_files(u, f2, 5, 'l2');
        FOR k IN 1..2 LOOP
          n3 := '세부_' || k;
          f3 := pg_temp.add_folder(u, f2, n3, f1 || '/' || f2 || '/', n1 || '/' || n2 || '/');
          PERFORM pg_temp.add_files(u, f3, 2, 'l3');
        END LOOP;
      END LOOP;
    END LOOP;
    -- 헤비 유저(앞 10명): 한 폴더에 파일 2,700
    IF u < (SELECT min(user_seq) + 10 FROM tb_user WHERE user_id LIKE 'perf%@perf.test') THEN
      fb := pg_temp.add_folder(u, NULL, '대용량폴더', NULL, NULL);
      PERFORM pg_temp.add_files(u, fb, 2700, 'bulk');
    END IF;
  END LOOP;
END $$;

-- 저장소 키(같은 문장 CTE 의 INSERT 행은 UPDATE 에서 안 보여서 따로)
UPDATE tb_resource SET resource_save_name = user_seq || '/' || resource_seq WHERE resource_type = 'FILE' AND resource_save_name IS NULL;

-- 사용량 반영(업로드 API 와 같게 use_quota_byte = 파일 크기 합)
UPDATE tb_user u SET use_quota_byte = s.total
FROM (SELECT user_seq, sum(size_byte) total FROM tb_resource WHERE resource_type = 'FILE' AND is_delete = 'N' GROUP BY user_seq) s
WHERE u.user_seq = s.user_seq;

ANALYZE tb_resource; ANALYZE tb_user;
SELECT resource_type, count(*) FROM tb_resource GROUP BY 1;
