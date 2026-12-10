-- -------------------------------------------------------------------------------------
-- complete 처리 중(COMPLETING) 취소(docs/design/upload-session-as-built.md §3.5).
--   PENDING 취소는 바로 FAILED(CANCELED) 로 끝내지만, COMPLETING 은 다른 요청이 조립·검사 중이라 그 자리에서 끝내면
--   정리(객체 삭제)와 조립이 엇갈린다. 그래서 취소 요청 시각만 남기고, 커밋 tx 의 COMPLETED 전환이 이 값이 있으면 0행이 되어
--   커밋이 통째로 롤백된다 — complete 처리하던 요청이 자기 진행 위치로 FAILED(CANCELED) + 정리를 등록한다.
--   이미 COMPLETED 면 취소는 늦은 것(반영 그대로). complete 처리 중 서버가 죽으면 지금처럼 COMPLETING 시간 초과가 정리한다.
-- 컬럼 추가(NULL 허용, 기본값 없음)라 테이블 재작성 없음.
-- -------------------------------------------------------------------------------------

ALTER TABLE tb_upload_session ADD COLUMN cancel_requested_at timestamptz DEFAULT NULL;

COMMENT ON COLUMN tb_upload_session.cancel_requested_at IS 'COMPLETING 중 사용자 취소 요청 시각 — 있으면 커밋 tx 가 COMPLETED 로 바꾸지 않고 롤백, 세션은 FAILED(CANCELED)';
