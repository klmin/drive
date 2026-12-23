-- tb_pii_scan — 민감정보(개인정보) 탐지 결과(docs/design/pii-detection.md §3)
--   악성코드 검사와 같이 내용(스토리지 key) 단위 — 소유자가 바뀌는 이동에도 결과가 따라가고, 새 내용은 새 행이다.
--   찾은 값은 저장하지 않는다(이 테이블이 개인정보 모음이 되면 안 된다). 행이 없는 key = 검사 전.
CREATE TABLE tb_pii_scan (
  content_key      varchar(255) NOT NULL PRIMARY KEY,
  user_seq         integer      NOT NULL,
  resource_seq     bigint       NOT NULL,
  level            varchar(10)  NOT NULL,
  counts           jsonb        NOT NULL DEFAULT '{}',
  first_page       integer      DEFAULT NULL,
  truncated        boolean      NOT NULL DEFAULT false,
  detector_version integer      NOT NULL,
  scanned_date     timestamptz  NOT NULL
);
CREATE INDEX idx_pii_scan_found ON tb_pii_scan (scanned_date DESC) WHERE level <> 'NONE';
CREATE INDEX idx_pii_scan_resource ON tb_pii_scan (user_seq, resource_seq);
COMMENT ON TABLE  tb_pii_scan                  IS '민감정보 탐지 결과 — 내용(스토리지 key) 단위, 값은 저장하지 않는다';
COMMENT ON COLUMN tb_pii_scan.content_key      IS '검사한 내용의 스토리지 key(resource_save_name)';
COMMENT ON COLUMN tb_pii_scan.user_seq         IS '검사를 부른 파일의 드라이브 소유자';
COMMENT ON COLUMN tb_pii_scan.resource_seq     IS '검사를 부른 파일';
COMMENT ON COLUMN tb_pii_scan.level            IS 'NONE / LOW / HIGH — 공유 경고는 HIGH 만';
COMMENT ON COLUMN tb_pii_scan.counts           IS '유형별 건수(예: {"RRN":3,"PHONE":12})';
COMMENT ON COLUMN tb_pii_scan.first_page       IS '처음 찾은 쪽(HIGH 유형 우선, 모르면 NULL)';
COMMENT ON COLUMN tb_pii_scan.truncated        IS '추출 본문이 상한에 걸려 앞부분만 검사';
COMMENT ON COLUMN tb_pii_scan.detector_version IS '탐지 규칙 판 — 올리면 백필로 다시 검사';
COMMENT ON COLUMN tb_pii_scan.scanned_date     IS '검사 시각';
