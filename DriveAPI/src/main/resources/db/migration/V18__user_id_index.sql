-- -------------------------------------------------------------------------------------
-- user_id 로 계정을 찾는 쿼리(로그인, userId 중복 검사, userId 로 테넌트 찾기)용 인덱스.
--   실행 계획을 재사용하면(application.yml plan_cache_mode = force_generic_plan) 바인드 값을 모르는 채 계획하므로
--   부분 유니크 인덱스 uniq_active_user_id(WHERE status <> 'DELETED')를 쓸 수 없고 계정을 모두 훑는다.
--   측정(계정 10만 명, 한 테넌트에 8만 명, generic plan): 로그인 10.4ms → 0.04ms, 중복 검사 10.6ms → 0.06ms.
-- 주의: 만드는 동안 tb_user 쓰기가 막힌다(계정 수만큼이라 짧다).
-- -------------------------------------------------------------------------------------

CREATE INDEX idx_user_user_id ON tb_user (user_id);
