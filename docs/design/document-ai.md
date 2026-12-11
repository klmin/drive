# 문서 AI: 본문 추출·요약·Q&A·전체 검색

> 작성: 2026-12-11. 기준 main `1d08384`.
> 원칙: **처음엔 한 프로세스로 다 만들고, 측정한 뒤에 떼어낸다.** 대신 나중에 코드 수정 없이 설정만으로 뗄 수 있게 경계(포트·토픽·토글)는 처음부터 둔다.

## 0. 범위

| 기능 | 사용자가 보는 것 | LLM |
|---|---|---|
| 파일 요약 | 파일 우클릭/상세 패널 → "AI 요약" | O (요청 시 1회, 버전별 캐시) |
| Q&A | "내 드라이브에 물어보기" → 답변 + 근거 파일·위치 | O (하이브리드 검색 → 근거 청크 → 답변) |
| 전체 검색 | 기존 검색창이 파일명 + **본문**까지, 하이라이트 | X |

별도 앱이 아니라 기존 DriveFront에 붙인다. 외부 API로 본문이 나가므로 **테넌트 opt-in(기본 꺼짐)**.

## 1. 전체 흐름

```
[업로드 커밋 / 이름변경 / 이동 / 휴지통 / 복원 / 영구삭제]
        │  같은 트랜잭션
        ▼
  tb_outbox_event ──(relay, ShedLock 폴링)──▶ Kafka
                                              ├─ drive.resource.content   (CONTENT_CHANGED)
                                              │      ▼
                                              │  [추출기] S3 → Tika → PG(tb_document_chunk), status=EXTRACTED
                                              │      ▼ publish
                                              │  drive.document.extracted
                                              │      ▼
                                              │  [색인기] PG 청크 → 임베딩 → OpenSearch, status=INDEXED
                                              │
                                              └─ drive.resource.metadata  (RENAMED/MOVED/TRASHED/RESTORED/PURGED)
                                                     ▼
                                                 [메타 갱신기] OpenSearch 부분 갱신/삭제

[요약 클릭]  PG 청크(본문) → LLM → tb_document_summary 캐시 (S3 안 읽음. 미추출이면 그 자리에서 추출 1회)
[Q&A]       OpenSearch 하이브리드(BM25 + kNN) + 권한 필터 → PG 권한 재확인 → LLM
[전체 검색]  OpenSearch(nori, 파일명+본문) → 파일 단위 collapse + 하이라이트 → PG 권한 재확인
```

### 역할 분담: PG가 원본, OpenSearch는 파생 색인

| 저장소 | 가진 것 | 이유 |
|---|---|---|
| PG | 추출 본문(청크), 요약, 색인 상태, outbox | 원본. 트랜잭션·권한·백업이 이미 여기 있음. 색인을 통째로 날려도 PG에서 재구성 |
| OpenSearch | 파일 메타 + 청크 본문 + 벡터 | 검색 전용. **벡터는 여기만** 둔다 |
| S3 | 원본 파일 | 추출 단계에서만 읽음 |

OpenSearch를 고른 이유: Apache 2.0(설치형 배포 라이선스 부담 없음), nori, k-NN, 하이브리드 검색. pgvector는 거치지 않고 바로 간다.

## 2. 이벤트 (outbox + Kafka)

### 2-1. `tb_outbox_event`
```sql
create table tb_outbox_event (
    outbox_seq     bigint generated always as identity primary key,
    aggregate_type varchar(30)  not null,   -- RESOURCE
    aggregate_seq  bigint       not null,   -- resource_seq (Kafka key)
    user_seq       bigint       not null,   -- 드라이브 소유자
    event_type     varchar(30)  not null,   -- CONTENT_CHANGED, RENAMED, MOVED, TRASHED, RESTORED, PURGED
    payload        jsonb        not null default '{}',
    register_date  timestamptz  not null default now(),
    published_date timestamptz
);
create index idx_outbox_unpublished on tb_outbox_event (outbox_seq) where published_date is null;
```
- 이벤트는 **ID만**(thin). 컨슈머는 항상 PG에서 현재 상태를 다시 읽는다 → 순서가 꼬이거나 중복돼도 결과가 같다(멱등·reconcile).
- 공유 변경 이벤트는 **없다**. 권한은 질의 시점 필터로 처리한다(§4-3).
- relay: ShedLock 스케줄러가 `published_date is null`을 배치로 읽어 발행 → 마킹. 발행된 행은 기존 삭제 배치 패턴으로 정리.
- 발행 포트 `OutboxPublisher` 뒤에 Kafka 구현. 설치처에서 Kafka 없이 돌릴 **DB 폴링 구현**도 같은 포트로 가능하게 둔다(지금은 만들지 않음).

### 2-2. 토픽

| 토픽 | 이벤트 | 컨슈머 | 비고 |
|---|---|---|---|
| `drive.resource.content` | CONTENT_CHANGED | 추출기 | 무거움 |
| `drive.resource.metadata` | RENAMED, MOVED, TRASHED, RESTORED, PURGED | 메타 갱신기 | 가벼움. 큰 파일 추출에 막히지 않게 분리(삭제 지연 = 보안 문제) |
| `drive.document.extracted` | EXTRACTED | 색인기 | 임베딩 재시도·모델 교체 시 Tika 재실행 없이 여기만 재투입 |
| `*.dlq` | 위 각각 | - | 재시도 초과분 |

- key = `resource_seq` → 같은 파일 이벤트는 같은 파티션에서 순서대로.
- 재시도: `DefaultErrorHandler` + 지수 백오프 → DLQ.

## 3. PG 테이블

모두 기존 리소스 테이블처럼 `PARTITION BY HASH (user_seq)`.

### `tb_document_index` — 파일별 상태
| 컬럼 | 설명 |
|---|---|
| user_seq, resource_seq | PK |
| version_number | 처리한 버전 |
| status | PENDING / EXTRACTED / INDEXED / FAILED / UNSUPPORTED / TOO_LARGE |
| text_length, chunk_count | |
| embedding_model | 모델 교체 시 재임베딩 대상 판별 |
| fail_reason, attempt | |
| update_date | |

### `tb_document_chunk` — 추출 본문(현재 버전만)
PK (user_seq, resource_seq, version_number, chunk_no) / content / char_start, char_end / page_no / token_count.
새 버전이 추출되면 이전 버전 청크는 같은 트랜잭션에서 삭제.

### `tb_document_summary` — 요약 캐시
PK (user_seq, resource_seq, version_number) / summary / model / prompt_version / input_tokens, output_tokens / register_user_seq, register_date.
`prompt_version`이 바뀌면 캐시 무효.

## 4. OpenSearch

### 4-1. 인덱스
`drive-docs` alias → `drive-docs-v1`. 매핑 변경은 v2 생성 → PG에서 재색인 → alias 교체.

| 문서 | id | 필드 |
|---|---|---|
| FILE | `f-{resourceSeq}` | tenant_seq, drive_user_seq, resource_seq, ancestor_seqs(full_path_seq 분해), name(nori + keyword), ext, content_type, size, updated_at |
| CHUNK | `c-{resourceSeq}-{version}-{chunkNo}` | 위 메타 + content(nori), embedding(knn_vector, HNSW, cosine), page_no |

### 4-2. 메타 이벤트 처리
- RENAMED/MOVED: `update_by_query`(resource_seq, 폴더면 ancestor_seqs 기준)로 name/ancestor_seqs 갱신.
- TRASHED/PURGED: 해당 파일(폴더면 하위 전체) 문서 삭제.
- RESTORED: PG 청크로 재색인(임베딩 재계산 없이 하려면 색인기가 재사용 — 1차는 재계산 허용).

### 4-3. 권한 필터 (질의 시점)
```
S = 나에게 공유된 resource_seq (tb_share_target.user_seq = me, can_view='Y', 미만료)
filter: tenant_seq = T AND (drive_user_seq = me OR resource_seq ∈ S OR ancestor_seqs ∈ S)
```
공유가 바뀌어도 재색인이 필요 없다. 결과는 반환 전에 PG 권한 검사를 한 번 더 통과시킨다(색인 지연 대비).

### 4-4. 용량 메모
1536차원 float ≈ 6KB/청크 → 1천만 청크 ≈ 60GB(+HNSW 그래프). 필요하면 차원 축소(`dimensions` 파라미터)나 양자화.

## 5. 처리 단계별 경계 (지금 할 것 / 경계만 둘 것)

| # | 항목 | 지금 | 나중(측정 후) |
|---|---|---|---|
| ① | 토픽 content / metadata 분리 | **한다** | - |
| ② | 추출 / 색인 2단계 | **한다** | - |
| ③ | 워커 프로세스 분리 | `drive.document.worker.enabled` 토글만. 한 프로세스에서 같이 실행 | SaaS: 같은 이미지로 워커 Deployment 분리(WAS는 토글 off) |
| ④ | Tika 격리 | in-process + 크기 상한·writeLimit·파일당 타임아웃 | `TextExtractor` 구현만 Tika Server(HTTP)로 교체 |

### 기본 제한값(설정으로 노출)
```yaml
drive:
  document:
    enabled: false                 # 테넌트 opt-in 과 별개의 전역 스위치
    worker:
      enabled: true
      extract-concurrency: 2
      index-concurrency: 4
    extract:
      max-file-size: 50MB
      write-limit: 2000000         # 추출 글자 수 상한
      timeout: 60s
      supported-ext: [pdf, docx, doc, pptx, ppt, xlsx, xls, hwp, hwpx, txt, md, csv, html]
    chunk:
      size-tokens: 800
      overlap-tokens: 100
  ai:
    summary:
      max-input-tokens: 100000     # 넘으면 map-reduce(청크 요약 → 합치기)
```

## 6. 포트와 패키지

기존 `document` 패키지(웹오피스 문서 생성)와 겹치지 않게 `docai`로 둔다.

```
com.thinkfree.drive.outbox          OutboxEvent, OutboxAppender, OutboxRelay, OutboxPublisher(port), KafkaOutboxPublisher
com.thinkfree.drive.docai.extract   TextExtractor(port), TikaTextExtractor, Chunker, ContentConsumer
com.thinkfree.drive.docai.index     Embedder(port), SearchIndex(port), OpenSearchIndex, ExtractedConsumer, MetadataConsumer
com.thinkfree.drive.docai.summary   DocumentSummarizer(port), ChatClientSummarizer, SummaryController
com.thinkfree.drive.docai.qa        DocumentQa, QaController
com.thinkfree.drive.docai.search    FullTextSearch, SearchController (기존 검색 API 대체 시점에 연결)
```
- LLM·임베딩: Spring AI `spring-ai-starter-model-openai` (`ChatClient`, `EmbeddingModel`). Boot 4.2 호환 버전 확인 후 추가.
- 키는 환경변수 `OPENAI_API_KEY`로만. **커밋 금지.**

## 7. 구현 단계

### Phase 1 — 파이프라인
- [x] 인프라: `docker-compose.local.yml`에 Kafka(KRaft 단일 노드), OpenSearch(+ nori 플러그인), Dashboards(선택) — `--profile docai`
- [x] 의존성: spring-kafka, spring-ai openai starter — opensearch-java 대신 RestClient + Jackson 3 로 REST 직접 호출(opensearch-java 기본 매퍼가 Jackson 2 라 이 프로젝트 클래스패스와 맞지 않음, `SearchIndex` 포트 뒤에 숨김)
- [x] V12 마이그레이션: outbox / document_index / document_chunk / document_summary
- [x] outbox append: 업로드 커밋(신규·새 버전·덮어쓰기·복원 모두 `UploadCommitService.complete`), 파일 이름변경, 이동, 휴지통, 복원, 영구삭제(사용자·휴지통 정리 포함) — 폴더 이름변경은 색인 필드에 영향 없음(경로는 seq 기반)
- [x] relay + Kafka 발행, 토픽 3개 + DLQ
- [x] 추출기: Tika 제한값, 청킹, 상태 전이, extracted 발행
- [x] 색인기: 임베딩 배치, OpenSearch bulk, 상태 INDEXED
- [x] 메타 갱신기
- [x] 백필: 기존 파일을 outbox에 CONTENT_CHANGED로 일괄 투입 — `POST /api/v1/admins/document-ai/backfill`(테넌트 단위, 비동기)
- [x] 지표: §8 (`drive.outbox.*`, `drive.docai.*` — 컨슈머 랙은 Kafka 클라이언트 지표 `kafka.consumer.fetch.manager.records.lag`)

### Phase 2 — 요약
- [x] `GET/POST /api/v1/resources/{seq}/summary` (권한 = 보기 권한) — GET 은 조회만, POST 가 생성(본문이 외부로 나가므로 사용자가 누를 때만)
- [x] 미추출이면 그 자리에서 추출 1회 후 요약, 결과 버전별 캐시(덮어쓰기는 버전 번호가 같아 내용 key 로 구분) — 입력 상한 초과 시 map-reduce. 설정은 `drive.document.summary.*`
- [x] 프론트: 상세 패널 "AI 요약" 탭(로딩·실패·미지원 형식 상태) — `/config` 의 `documentAiStatus` 가 true 일 때만 보인다

### Phase 3 — Q&A
- [x] 하이브리드 검색(BM25 + kNN, 점수 결합) + 권한 필터 — 점수 척도가 달라 순위 결합(RRF, k=60)을 앱에서 한다(search pipeline 불필요). kNN 은 lucene 엔진 필터로 탐색 중에 거른다. 공유 루트 S 는 보기 권한·만료 전 대상 공유만. 결과는 리소스 화면과 같은 권한 조회로 한 번 더 거른다(휴지통 포함)
- [x] 근거 청크 상위 k개 → 프롬프트 → 답변 + 출처(파일·페이지) — `POST /api/v1/document-ai/questions`. 근거가 없으면 LLM 을 부르지 않는다. 설정은 `drive.document.qa.*`
- [x] 프론트: 질문 패널, 출처 클릭 시 파일 열기 — 검색 결과 위 "AI 에게 묻기"(검색어를 질문으로, 누를 때만 전송)

### Phase 4 — 전체 검색 전환
- [x] 파일명 + 본문 검색, 파일 단위 collapse, 하이라이트 — 본문은 OpenSearch(낱말 모두 포함, `collapse: resource_seq`, HTML 이스케이프 + `<em>`), 파일명은 기존 LIKE. 응답 항목에 `contentHighlight`
- [x] 기존 검색 API 뒤에 토글로 연결(off면 기존 DB 검색) — `GET /api/v1/resources?st=ALL&sk=` 그대로. 본문 매치 파일을 기존 쿼리에 `이름 LIKE OR resource_seq IN (본문 매치)` 로 넘겨 권한·필터·정렬·커서는 기존 쿼리가 맡는다. 토글 `drive.document.search.enabled`(+ 테넌트 opt-in), 색인 장애 시 이름 검색으로 내려간다. 본문 매치는 점수 상위 `max-files`(200)개까지

### 공통
- [x] 테넌트 opt-in 플래그(기본 off), 관리자 화면 토글 — 관리자 > 시스템 설정 > 문서 AI 설정(사용 여부, 상태별 파일 수, 기존 파일 색인)
- [x] 테스트: 추출기(픽스처 문서), 권한 필터(소유/공유/상위폴더 공유/만료), outbox 멱등, Testcontainers(Kafka, OpenSearch)

## 8. 측정 계획과 판단 기준

먼저 한 프로세스로 다 붙인 뒤 측정한다.

### 지표 (Prometheus/Grafana)
- Kafka 컨슈머 랙(토픽별)
- 단계별 처리 시간: 추출(형식별), 임베딩, OpenSearch bulk
- 상태별 건수: PENDING/EXTRACTED/INDEXED/FAILED/UNSUPPORTED/TOO_LARGE, 실패 사유
- 임베딩·LLM 호출 수, 토큰, 429 횟수
- JVM 힙/GC, 프로세스 CPU
- 이벤트 발생 → 검색 가능까지의 지연(end-to-end)

### 시나리오
1. 기준선: docai 끈 상태로 기존 k6 업로드·다운로드·탐색 p95
2. 같은 k6 + docai 켜기(워커 같은 프로세스) → p95 변화
3. 백필 1만 파일(형식 혼합) 처리량, 랙 회복 시간
4. 큰 파일/깨진 파일 혼합 → 타임아웃·OOM 여부
5. 삭제 이벤트가 추출 적체 중에도 수 초 안에 반영되는지(metadata 토픽 분리 효과)

### 판단표
| 관찰 | 조치 |
|---|---|
| content 랙이 계속 증가 | 파티션·추출 동시성 증가, 워커 Pod 추가 |
| docai 켠 상태에서 WAS p95가 기준선 대비 유의미하게 상승 | ③ 워커 분리 |
| OOM·추출 타임아웃 빈발 | ④ Tika Server |
| 임베딩 429 | 색인 동시성↓, 배치 크기 조정 |
| 위 어느 것도 아님 | 한 프로세스 유지 |

측정 결과와 판단: [document-ai-measurement.md](document-ai-measurement.md)
