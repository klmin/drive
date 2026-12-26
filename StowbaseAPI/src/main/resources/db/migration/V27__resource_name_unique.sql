-- -------------------------------------------------------------------------------------
-- 같은 위치(소유자·부모 폴더)에 같은 종류·같은 이름의 살아 있는 항목이 둘 생기지 않게 하는 유니크 인덱스.
--   평소 중복은 앱의 잠금(소유자 사용자 행 → 부모 폴더 행)과 번호 매기기가 막는다. 잠금을 빠뜨린 경로가 생겨도 DB 가 막는 마지막 장치다.
-- resource_type 포함: 파일과 폴더는 같은 이름을 쓸 수 있다(이름 검사·번호 매기기가 종류별).
-- NULLS NOT DISTINCT: 루트는 parent_folder_seq 가 NULL 이라, 없으면 루트의 중복을 막지 못한다.
-- WHERE is_delete = 'N': 휴지통에는 같은 이름이 여럿 있을 수 있다(버린 항목은 복원할 때 번호를 다시 매긴다. 함께 버려진 하위는 아래 정리 참고).
-- 위반 오류에는 이 이름이 아니라 파티션별 인덱스 이름(tb_resource_p0_user_seq_... )이 나온다.
-- 주의: V8 과 같이 파티션 테이블이라 CONCURRENTLY 를 못 쓰고, 만드는 동안 tb_resource 쓰기가 막힌다.
-- -------------------------------------------------------------------------------------

-- 이미 있는 중복은 먼저 만든 것만 두고 나머지 이름 끝에 " (중복 seq-임의값)" 을 붙인다. 중복이 하나라도 있으면 인덱스를 못 만들어 서버가 뜨지 않는다.
-- seq 는 정리한 이름끼리 겹치지 않게, 임의값은 사용자가 그 이름을 미리 만들어 둘 수 없게 한다. 폴더는 하위 폴더의 full_path 도 함께 고친다.
-- 폴더와 함께 휴지통에 간 하위(delete_parent_folder_seq 있음)도 고친다 — 폴더를 복원하면 하위는 이름을 다시 정하지 않고 한 번에 살아나, 중복이 있으면 복원이 계속 실패한다.
LOCK TABLE tb_resource IN SHARE ROW EXCLUSIVE MODE;
-- 이관 직후처럼 통계가 없으면 아래 반복문의 조회가 엉뚱한 인덱스를 골라, 항목마다 그 사용자의 행을 모두 훑는다
ANALYZE tb_resource;

DO $$
DECLARE
    dup       record;
    tree_seqs bigint[];
    suffix    text;
    ext_part  text;
    new_name  text;
    old_path  text;
    new_path  text;
BEGIN
    FOR dup IN
        SELECT user_seq, resource_seq, resource_type, resource_name, ext, full_path_seq, is_delete
          FROM (SELECT r.*, row_number() OVER (PARTITION BY user_seq, delete_parent_folder_seq, parent_folder_seq, resource_type, resource_name
                                               ORDER BY resource_seq) AS nth
                  FROM tb_resource r
                 WHERE is_delete = 'N' OR delete_parent_folder_seq IS NOT NULL) d
         WHERE nth > 1
         ORDER BY resource_seq
    LOOP
        suffix := ' (중복 ' || dup.resource_seq || '-' || left(gen_random_uuid()::text, 8) || ')';
        ext_part := CASE WHEN dup.resource_type = 'FILE' AND dup.ext <> '' AND right(dup.resource_name, length(dup.ext) + 1) = '.' || dup.ext
                         THEN '.' || dup.ext ELSE '' END;
        new_name := left(left(dup.resource_name, length(dup.resource_name) - length(ext_part)), 255 - length(suffix) - length(ext_part))
                    || suffix || ext_part;

        IF dup.resource_type = 'FOLDER' AND dup.full_path_seq <> '' THEN
            -- 앞 순서에서 상위 폴더 이름이 바뀌었을 수 있어 경로는 지금 값을 다시 읽는다
            SELECT full_path INTO old_path FROM tb_resource WHERE user_seq = dup.user_seq AND resource_seq = dup.resource_seq;
            new_path := left(old_path, length(old_path) - length(dup.resource_name) - 1) || new_name || '/';
            -- 하위는 부모를 따라 내려가며 찾는다(인덱스) — full_path_seq LIKE 는 폴더마다 그 사용자의 행을 모두 훑는다
            WITH RECURSIVE tree AS (
                SELECT dup.resource_seq AS resource_seq
                UNION
                SELECT c.resource_seq
                  FROM tree t
                  JOIN tb_resource c ON c.user_seq = dup.user_seq AND c.parent_folder_seq = t.resource_seq AND c.resource_type = 'FOLDER'
            )
            SELECT array_agg(resource_seq) INTO tree_seqs FROM tree;
            UPDATE tb_resource
               SET full_path = new_path || substr(full_path, length(old_path) + 1)
             WHERE user_seq = dup.user_seq AND resource_seq = ANY (tree_seqs) AND starts_with(full_path, old_path);
        END IF;

        UPDATE tb_resource
           SET resource_name = new_name, original_file_name = new_name, copy_number = 0
         WHERE user_seq = dup.user_seq AND resource_seq = dup.resource_seq;
        IF dup.resource_type = 'FILE' AND dup.is_delete = 'N' THEN
            -- 앱의 이름 변경과 같은 이벤트 — 검색 색인의 파일 이름을 맞춘다
            INSERT INTO tb_outbox_event (aggregate_type, aggregate_seq, user_seq, event_type)
            VALUES ('RESOURCE', dup.resource_seq, dup.user_seq, 'RENAMED');
        END IF;
        RAISE NOTICE '이름 중복 정리: user_seq=%, resource_seq=%', dup.user_seq, dup.resource_seq;
    END LOOP;
END $$;

CREATE UNIQUE INDEX uniq_resource_name
    ON tb_resource (user_seq, parent_folder_seq, resource_type, resource_name) NULLS NOT DISTINCT
    WHERE is_delete = 'N';
