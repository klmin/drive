-- 자동 분류·태그(docs/design/auto-tag.md)
--   추출 상태 행에 얹는다 — 소유자 이동·영구 삭제를 이미 이 행이 따라간다. 옛 내용의 분류는 label_content_key 로 가린다.
--   모두 NULL 허용·기본값 없음이라 테이블을 다시 쓰지 않는다. 값은 코드의 고정 목록(DocumentType·DocumentTag) 이름.
ALTER TABLE tb_document_index
  ADD COLUMN document_type     varchar(30)   DEFAULT NULL,
  ADD COLUMN tags              varchar(30)[] DEFAULT NULL,
  ADD COLUMN label_content_key varchar(255)  DEFAULT NULL,
  ADD COLUMN label_version     varchar(20)   DEFAULT NULL;
COMMENT ON COLUMN tb_document_index.document_type     IS '문서 종류(AI 분류). 고르지 못했으면 NULL';
COMMENT ON COLUMN tb_document_index.tags              IS '주제 태그(AI 분류)';
COMMENT ON COLUMN tb_document_index.label_content_key IS '분류한 내용의 스토리지 key — NULL 이면 분류 전, 지금 내용의 key 와 다르면 옛 분류(보이지 않고 다시 분류한다)';
COMMENT ON COLUMN tb_document_index.label_version     IS '분류한 분류기의 판 — 지금 판과 다르면 백필로 다시 분류';
