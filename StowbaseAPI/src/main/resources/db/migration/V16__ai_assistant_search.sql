-- AI 어시스턴트 자연어 검색(docs/design/ai-assistant-nl-search.md §6)
--   찾기 턴은 답변 대신 해석한 조건과 결과 첫 페이지를 남긴다. status 에 FILES 가 더해진다(varchar 라 DDL 없음).
ALTER TABLE tb_ai_turn
  ADD COLUMN criteria jsonb DEFAULT NULL,
  ADD COLUMN files    jsonb NOT NULL DEFAULT '[]';
COMMENT ON COLUMN tb_ai_turn.status   IS 'ANSWERED / NO_SOURCES / SCOPE_UNAVAILABLE / FILES';
COMMENT ON COLUMN tb_ai_turn.criteria IS '찾기 턴의 해석된 조건(검색어·형식·소유자·수정일·정렬) — 칩 표시·재검색 재료. 묻기 턴은 NULL';
COMMENT ON COLUMN tb_ai_turn.files    IS '찾기 결과 첫 페이지 스냅숏 — 다시 열 때 권한을 다시 확인한다';
