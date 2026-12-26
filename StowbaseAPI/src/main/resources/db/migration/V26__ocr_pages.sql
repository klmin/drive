-- 일부 쪽만 OCR 할 PDF(docs/design/ocr.md) — 글자가 그림이나 도형으로만 있는 쪽 번호를 적어 둔다.
--   값이 있으면 상태와 상관없이 대기열에 있다. 나머지 쪽의 본문으로 이미 검색·요약되는 문서라 PENDING 으로 두지 않는다.
--   대기열은 2초마다 조회한다. 기다리는 행만 담는 부분 인덱스라 작고, 만드는 동안 tb_document_index 쓰기만 잠깐 막힌다(문서 한 건에 한 행).
ALTER TABLE tb_document_index ADD COLUMN ocr_pages integer[] DEFAULT NULL;
COMMENT ON COLUMN tb_document_index.ocr_pages IS 'OCR 로 읽을 쪽 번호(1부터) — NULL 이고 PENDING 이면 앞에서부터 모든 쪽';
COMMENT ON COLUMN tb_document_index.claimed_until IS 'OCR 을 기다릴 때 이 시각까지 다른 워커가 집지 않는다 — 읽는 중이거나, 스토리지 장애로 쉬는 중';
CREATE INDEX idx_document_index_ocr_pages ON tb_document_index (update_date) WHERE ocr_pages IS NOT NULL;
