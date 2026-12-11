-- -------------------------------------------------------------------------------------
-- 문서 AI(docs/design/document-ai.md §2·§3) — outbox, 본문 추출 상태·청크, 요약 캐시.
--   PG 가 원본이고 OpenSearch 는 파생 색인이다: 색인을 통째로 날려도 여기서 재구성한다.
--   새 테이블만 추가한다(기존 테이블 변경 없음).
-- -------------------------------------------------------------------------------------

-- tb_outbox_event — 도메인 이벤트 발행 대기열(트랜잭셔널 outbox)
--   리소스를 바꾸는 트랜잭션 안에서 같이 넣고(커밋되면 둘 다, 롤백되면 둘 다 없음), relay(ShedLock 스케줄러)가 Kafka 로 보낸 뒤 published_date 를 채운다.
--   이벤트는 ID 만(thin) 싣는다 — 컨슈머는 항상 PG 에서 현재 상태를 다시 읽는다(중복·순서 꼬임에도 결과가 같다).
--   전역 대기열이라 파티션 없음(tb_storage_deletion 과 같은 방침). 발행된 행은 relay 가 보관 기간 뒤 지운다.
CREATE TABLE tb_outbox_event (
  outbox_seq     bigint       GENERATED ALWAYS AS IDENTITY,
  aggregate_type varchar(30)  NOT NULL,
  aggregate_seq  bigint       NOT NULL,
  user_seq       integer      NOT NULL,
  event_type     varchar(30)  NOT NULL,
  payload        jsonb        NOT NULL DEFAULT '{}',
  register_date  timestamptz  NOT NULL DEFAULT now(),
  published_date timestamptz  DEFAULT NULL,
  PRIMARY KEY (outbox_seq)
);
CREATE INDEX idx_outbox_unpublished ON tb_outbox_event (outbox_seq) WHERE published_date IS NULL;
CREATE INDEX idx_outbox_published_date ON tb_outbox_event (published_date) WHERE published_date IS NOT NULL;
COMMENT ON TABLE  tb_outbox_event                IS '도메인 이벤트 발행 대기열(outbox)';
COMMENT ON COLUMN tb_outbox_event.outbox_seq     IS 'outbox seq(발행 순서)';
COMMENT ON COLUMN tb_outbox_event.aggregate_type IS '대상 종류(RESOURCE, USER)';
COMMENT ON COLUMN tb_outbox_event.aggregate_seq  IS '대상 seq — Kafka key(같은 대상 이벤트는 같은 파티션에서 순서대로)';
COMMENT ON COLUMN tb_outbox_event.user_seq       IS '드라이브 소유자 seq';
COMMENT ON COLUMN tb_outbox_event.event_type     IS '이벤트(CONTENT_CHANGED, RENAMED, MOVED, TRASHED, RESTORED, PURGED, EXTRACTED)';
COMMENT ON COLUMN tb_outbox_event.payload        IS '부가 값(JSON) — ID 등 최소한만';
COMMENT ON COLUMN tb_outbox_event.register_date  IS '이벤트 발생 시각';
COMMENT ON COLUMN tb_outbox_event.published_date IS 'Kafka 발행 시각(NULL = 미발행)';

-- tb_document_index — 파일별 추출·색인 상태
--   content_key = 처리한 내용의 스토리지 key(resource_save_name). 덮어쓰기는 버전 번호를 바꾸지 않으므로 내용 동일성은 이 값으로 판단한다.
CREATE TABLE tb_document_index (
  user_seq        integer       NOT NULL,
  resource_seq    bigint        NOT NULL,
  version_number  integer       NOT NULL,
  content_key     varchar(255)  NOT NULL,
  status          varchar(20)   NOT NULL,
  text_length     integer       NOT NULL DEFAULT 0,
  chunk_count     integer       NOT NULL DEFAULT 0,
  truncated       boolean       NOT NULL DEFAULT false,
  embedding_model varchar(100)  DEFAULT NULL,
  fail_reason     varchar(1000) DEFAULT NULL,
  attempt         integer       NOT NULL DEFAULT 0,
  update_date     timestamptz   NOT NULL,
  PRIMARY KEY (user_seq, resource_seq)
) PARTITION BY HASH (user_seq);
CREATE TABLE tb_document_index_p0 PARTITION OF tb_document_index FOR VALUES WITH (MODULUS 2, REMAINDER 0);
CREATE TABLE tb_document_index_p1 PARTITION OF tb_document_index FOR VALUES WITH (MODULUS 2, REMAINDER 1);
CREATE INDEX idx_document_index_status ON tb_document_index (status);
COMMENT ON TABLE  tb_document_index                 IS '문서 AI 파일별 추출·색인 상태';
COMMENT ON COLUMN tb_document_index.version_number  IS '처리한 버전 번호';
COMMENT ON COLUMN tb_document_index.content_key     IS '처리한 내용의 스토리지 key — 현재 resource_save_name 과 다르면 다시 추출';
COMMENT ON COLUMN tb_document_index.status          IS 'PENDING / EXTRACTED / INDEXED / FAILED / UNSUPPORTED / TOO_LARGE';
COMMENT ON COLUMN tb_document_index.text_length     IS '추출 글자 수';
COMMENT ON COLUMN tb_document_index.chunk_count     IS '청크 수';
COMMENT ON COLUMN tb_document_index.truncated       IS '추출 글자 수 상한(write-limit)에 걸려 잘렸는지';
COMMENT ON COLUMN tb_document_index.embedding_model IS '색인에 쓴 임베딩 모델 — 모델 교체 시 재임베딩 대상 판별';
COMMENT ON COLUMN tb_document_index.fail_reason     IS '실패 사유';
COMMENT ON COLUMN tb_document_index.attempt         IS '추출 시도 횟수';
COMMENT ON COLUMN tb_document_index.update_date     IS '상태 변경 시각';

-- tb_document_chunk — 추출 본문(현재 내용만). 새 내용이 추출되면 같은 트랜잭션에서 이전 청크를 지운다
CREATE TABLE tb_document_chunk (
  user_seq       integer NOT NULL,
  resource_seq   bigint  NOT NULL,
  version_number integer NOT NULL,
  chunk_no       integer NOT NULL,
  content        text    NOT NULL,
  char_start     integer NOT NULL,
  char_end       integer NOT NULL,
  page_no        integer DEFAULT NULL,
  token_count    integer NOT NULL,
  PRIMARY KEY (user_seq, resource_seq, version_number, chunk_no)
) PARTITION BY HASH (user_seq);
CREATE TABLE tb_document_chunk_p0 PARTITION OF tb_document_chunk FOR VALUES WITH (MODULUS 2, REMAINDER 0);
CREATE TABLE tb_document_chunk_p1 PARTITION OF tb_document_chunk FOR VALUES WITH (MODULUS 2, REMAINDER 1);
COMMENT ON TABLE  tb_document_chunk             IS '문서 AI 추출 본문 청크(현재 내용만)';
COMMENT ON COLUMN tb_document_chunk.chunk_no    IS '청크 순번(0부터)';
COMMENT ON COLUMN tb_document_chunk.content     IS '청크 본문';
COMMENT ON COLUMN tb_document_chunk.char_start  IS '전체 본문에서 시작 위치(글자)';
COMMENT ON COLUMN tb_document_chunk.char_end    IS '전체 본문에서 끝 위치(글자, 미포함)';
COMMENT ON COLUMN tb_document_chunk.page_no     IS '시작 페이지(1부터, 페이지 개념이 없는 형식은 NULL)';
COMMENT ON COLUMN tb_document_chunk.token_count IS '추정 토큰 수';

-- tb_document_summary — 요약 캐시(버전별). prompt_version 이 바뀌면 무효
CREATE TABLE tb_document_summary (
  user_seq          integer      NOT NULL,
  resource_seq      bigint       NOT NULL,
  version_number    integer      NOT NULL,
  content_key       varchar(255) NOT NULL,
  summary           text         NOT NULL,
  model             varchar(100) NOT NULL,
  prompt_version    varchar(20)  NOT NULL,
  input_tokens      integer      DEFAULT NULL,
  output_tokens     integer      DEFAULT NULL,
  register_user_seq integer      NOT NULL,
  register_date     timestamptz  NOT NULL,
  PRIMARY KEY (user_seq, resource_seq, version_number)
) PARTITION BY HASH (user_seq);
CREATE TABLE tb_document_summary_p0 PARTITION OF tb_document_summary FOR VALUES WITH (MODULUS 2, REMAINDER 0);
CREATE TABLE tb_document_summary_p1 PARTITION OF tb_document_summary FOR VALUES WITH (MODULUS 2, REMAINDER 1);
COMMENT ON TABLE  tb_document_summary                IS '문서 AI 요약 캐시';
COMMENT ON COLUMN tb_document_summary.content_key    IS '요약한 내용의 스토리지 key — 덮어쓰기(버전 번호 그대로)로 내용이 바뀌면 무효';
COMMENT ON COLUMN tb_document_summary.summary        IS '요약 본문';
COMMENT ON COLUMN tb_document_summary.model          IS '요약 모델';
COMMENT ON COLUMN tb_document_summary.prompt_version IS '프롬프트 버전 — 바뀌면 캐시 무효';
COMMENT ON COLUMN tb_document_summary.input_tokens   IS '입력 토큰';
COMMENT ON COLUMN tb_document_summary.output_tokens  IS '출력 토큰';
