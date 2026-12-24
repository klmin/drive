-- 본문 추출 형식 판 — 추출 방식이 바뀌면 코드의 판(DocumentIndexState.TEXT_FORMAT)을 올리고, 낮은 판의 본문은 백필로 다시 추출한다.
--   1 = PDF 줄 끝 낱말이 다음 줄과 붙어 있던 때. 상수 기본값이라 테이블을 다시 쓰지 않는다.
ALTER TABLE tb_document_index ADD COLUMN text_format integer NOT NULL DEFAULT 1;
COMMENT ON COLUMN tb_document_index.text_format IS '본문을 추출한 형식 판 — 지금 판보다 낮은 PDF 는 백필로 다시 추출';
