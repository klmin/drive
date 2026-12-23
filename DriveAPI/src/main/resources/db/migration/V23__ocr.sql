-- OCR 대기열(docs/design/ocr.md) — 상태가 PENDING 인 tb_document_index 행이 곧 대기열이다. 워커가 한 행씩 점유해 읽는다.
ALTER TABLE tb_document_index ADD COLUMN claimed_until timestamptz DEFAULT NULL;
COMMENT ON COLUMN tb_document_index.claimed_until IS 'PENDING 일 때 이 시각까지 다른 워커가 집지 않는다 — 읽는 중이거나, 스토리지 장애로 쉬는 중';
COMMENT ON COLUMN tb_document_index.attempt       IS '추출 시도 횟수. PENDING 이면 시작했지만 끝을 보지 못한 OCR 시도 수 — 읽다 WAS 가 죽기를 되풀이하는 파일을 멈춘다';

-- 마지막으로 차례를 쓴 시각 — 가장 오래전에 쓴 테넌트를, 그 안에서 가장 오래전에 쓴 사용자를 먼저 읽는다.
-- 테넌트를 먼저 보므로 계정을 늘려도 다른 테넌트보다 앞서지 못한다
CREATE TABLE tb_ocr_turn (
  tenant_seq  integer     NOT NULL,
  user_seq    integer     NOT NULL,
  served_date timestamptz NOT NULL,
  PRIMARY KEY (tenant_seq, user_seq)
);
COMMENT ON TABLE  tb_ocr_turn             IS 'OCR 차례 — 테넌트·사용자별 공정 분배';
COMMENT ON COLUMN tb_ocr_turn.tenant_seq  IS '파일 소유자의 테넌트. 0 = 테넌트가 없는 사용자들';
COMMENT ON COLUMN tb_ocr_turn.user_seq    IS '파일 소유자. 0 = 테넌트 전체의 차례';
COMMENT ON COLUMN tb_ocr_turn.served_date IS '마지막으로 파일을 읽기 시작한 시각';
