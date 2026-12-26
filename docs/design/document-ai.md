# 문서 AI: 본문 추출·요약·Q&A·전체 검색

> 작성: 2026-12-11. 기준 main `1d08384`.
> 원칙: **처음엔 한 프로세스로 다 만들고, 측정한 뒤에 떼어낸다.** 대신 나중에 코드 수정 없이 설정만으로 뗄 수 있게 경계(포트·토픽·토글)는 처음부터 둔다.

## 0. 범위

| 기능 | 사용자가 보는 것 | LLM |
|---|---|---|
| 파일 요약 | 파일 우클릭/상세 패널 → "AI 요약" | O (요청 시 1회, 버전별 캐시) |
| 바뀐 점 요약 | 버전 비교 창 → "AI로 바뀐 점 요약" | O (누를 때마다, 저장 안 함) |
| Q&A | "내 드라이브에 물어보기" → 답변 + 근거 파일·위치 | O (하이브리드 검색 → 근거 청크 → 답변) |
| 전체 검색 | 기존 검색창이 파일명 + **본문**까지, 하이라이트 | X |

별도 앱이 아니라 기존 StowbaseFront에 붙인다. 외부 API로 본문이 나가므로 **테넌트 opt-in(기본 꺼짐)**.

## 1. 전체 흐름

```
[업로드 커밋 / 이름변경 / 이동 / 휴지통 / 복원 / 영구삭제]
        │  같은 트랜잭션
        ▼
  tb_outbox_event ──(relay, ShedLock 폴링)──▶ Kafka
                                              ├─ stowbase.resource.content   (CONTENT_CHANGED)
                                              │      ▼
                                              │  [추출기] S3 → Tika → PG(tb_document_chunk), status=EXTRACTED
                                              │      ▼ publish
                                              │  stowbase.document.extracted
                                              │      ▼
                                              │  [색인기] PG 청크 → 임베딩 → OpenSearch, status=INDEXED
                                              │
                                              └─ stowbase.resource.metadata  (RENAMED/MOVED/TRASHED/RESTORED/PURGED)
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
- 메시지 형식은 계약 파일(`StowbaseAPI/src/test/resources/contracts/outbox`)이 정하고 `OutboxContractTest` 가 보내는 쪽과 받는 쪽을 함께 검사한다.
- 발행 포트 `OutboxPublisher` 뒤에 Kafka 구현. 설치처에서 Kafka 없이 돌릴 **DB 폴링 구현**도 같은 포트로 가능하게 둔다(지금은 만들지 않음).

### 2-2. 토픽

| 토픽 | 이벤트 | 컨슈머 | 비고 |
|---|---|---|---|
| `stowbase.resource.content` | CONTENT_CHANGED | 추출기 | 무거움 |
| `stowbase.resource.metadata` | RENAMED, MOVED, TRASHED, RESTORED, PURGED | 메타 갱신기 | 가벼움. 큰 파일 추출에 막히지 않게 분리(삭제 지연 = 보안 문제) |
| `stowbase.document.extracted` | EXTRACTED | 색인기, 민감정보 검사, 분류(docs/design/auto-tag.md) | 임베딩 재시도·모델 교체 시 Tika 재실행 없이 여기만 재투입 |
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
| embedding_model | `모델#색인 형식 판`(예: `text-embedding-3-small#2`) — 모델이나 판이 바뀌면 다시 색인할 대상(백필 한 번, Tika 재실행 없음) |
| ocr_pages | 본문은 있지만 OCR 로 마저 읽을 쪽 번호 — 없으면 NULL(docs/design/ocr.md) |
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
`stowbase-docs` alias → `stowbase-docs-v1`. 매핑 변경은 v2 생성 → PG에서 재색인 → alias 교체.

| 문서 | id | 필드 |
|---|---|---|
| FILE | `f-{resourceSeq}` | tenant_seq, drive_user_seq, resource_seq, ancestor_seqs(full_path_seq 분해), name(nori + keyword), ext, content_type, size, updated_at, embedding(파일 대표 벡터 = 청크 벡터 평균을 길이 1로, 유사 문서용) |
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
| ③ | 워커 프로세스 분리 | `stowbase.document.worker.enabled` 토글만. 한 프로세스에서 같이 실행 | SaaS: 같은 이미지로 워커 Deployment 분리(WAS는 토글 off) |
| ④ | Tika 격리 | in-process + 크기 상한·writeLimit·파일당 타임아웃 | `TextExtractor` 구현만 Tika Server(HTTP)로 교체 |

### 기본 제한값(설정으로 노출)
```yaml
stowbase:
  document:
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
com.stowbase.common.outbox          OutboxEvent, OutboxAppender, OutboxRelay, OutboxPublisher(port), KafkaOutboxPublisher
com.stowbase.content.docai.extract   TextExtractor(port), TikaTextExtractor, Chunker, ContentConsumer
com.stowbase.content.docai.index     Embedder(port), SearchIndex(port), OpenSearchIndex, ExtractedConsumer, MetadataConsumer
com.stowbase.content.docai.summary   DocumentSummarizer(port), ChatClientSummarizer, SummaryController
com.stowbase.content.docai.qa        DocumentQa, QaController
com.stowbase.content.docai.search    FullTextSearch, SearchController (기존 검색 API 대체 시점에 연결)
```
- LLM·임베딩: Spring AI `spring-ai-starter-model-openai` (`ChatClient`, `EmbeddingModel`). Boot 4.2 호환 버전 확인 후 추가.
- 키는 환경변수 `OPENAI_API_KEY`로만. **커밋 금지.**

## 7. 구현 단계

### Phase 1 — 파이프라인
- [x] 인프라: `docker-compose.local.yml`에 Kafka(KRaft 단일 노드), OpenSearch(+ nori 플러그인), Dashboards(선택, `--profile dashboards`)
- [x] 의존성: spring-kafka, spring-ai openai starter — opensearch-java 대신 RestClient + Jackson 3 로 REST 직접 호출(opensearch-java 기본 매퍼가 Jackson 2 라 이 프로젝트 클래스패스와 맞지 않음, `SearchIndex` 포트 뒤에 숨김)
- [x] V12 마이그레이션: outbox / document_index / document_chunk / document_summary
- [x] outbox append: 업로드 커밋(신규·새 버전·덮어쓰기·복원 모두 `UploadCommitService.complete`), 파일 이름변경, 이동, 휴지통, 복원, 영구삭제(사용자·휴지통 정리 포함) — 폴더 이름변경은 색인 필드에 영향 없음(경로는 seq 기반)
- [x] relay + Kafka 발행, 토픽 3개 + DLQ
- [x] 추출기: Tika 제한값, 청킹, 상태 전이, extracted 발행
- [x] 색인기: 임베딩 배치, OpenSearch bulk, 상태 INDEXED
- [x] 메타 갱신기
- [x] 백필: 기존 파일을 outbox에 CONTENT_CHANGED로 일괄 투입 — `POST /api/v1/admins/document-ai/backfill`(테넌트 단위, 비동기)
- [x] 지표: §8 (`stowbase.outbox.*`, `stowbase.docai.*` — 컨슈머 랙은 Kafka 클라이언트 지표 `kafka.consumer.fetch.manager.records.lag`)

### Phase 2 — 요약
- [x] `GET/POST /api/v1/resources/{seq}/summary` (권한 = 보기 권한) — GET 은 조회만, POST 가 생성(본문이 외부로 나가므로 사용자가 누를 때만)
- [x] 미추출이면 그 자리에서 추출 1회 후 요약, 결과 버전별 캐시(덮어쓰기는 버전 번호가 같아 내용 key 로 구분) — 입력 상한 초과 시 map-reduce. 설정은 `stowbase.document.summary.*`
- [x] 프론트: 상세 패널 "AI 요약" 탭(로딩·실패·미지원 형식 상태) — `/config` 의 `documentAiStatus` 가 true 일 때만 보인다

### Phase 3 — Q&A
- [x] 하이브리드 검색(BM25 + kNN, 점수 결합) + 권한 필터 — 점수 척도가 달라 순위 결합(RRF, k=60)을 앱에서 한다(search pipeline 불필요). kNN 은 lucene 엔진 필터로 탐색 중에 거른다. 공유 루트 S 는 보기 권한·만료 전 대상 공유만. 결과는 리소스 화면과 같은 권한 조회로 한 번 더 거른다(휴지통 포함)
- [x] 근거 청크 상위 k개 → 프롬프트 → 답변 + 출처(파일·페이지) — `POST /api/v1/document-ai/questions`. 근거가 없으면 LLM 을 부르지 않는다. 설정은 `stowbase.document.qa.*`
  - 근거 품질 가드(E2E 점검 후 추가): ① 한 파일은 근거 `max-chunks-per-file`(4)개까지 — 같은 낱말이 반복되는 큰 파일이 두 검색 모두 상위를 차지해(RRF 가산) 키워드 1위 정답 파일을 밀어내던 문제. 처음에는 2였으나 긴 문서에서 답이 있는 쪽을 놓쳐 4로 올렸다([측정](document-ai-measurement.md#실제-문서로-다시-잰-결과)) ② kNN 은 관련 없어도 가장 가까운 청크를 돌려주므로 코사인 유사도 하한 `min-similarity`(0.2, OpenSearch `min_score`) — 이것이 없으면 '근거 없음'이 성립하지 않는다. 0.2 는 text-embedding-3-small 실측값([측정 문서](document-ai-measurement.md#실제-openai-품질-측정)) ③ 키워드 후보는 질문 낱말의 `min-term-match-percent`(40%, 올림) 이상 포함 — 흔한 낱말 하나('일정')만 겹친 문서 배제. 처음에는 60% 였으나 두 가지를 함께 묻는 질문이 키워드 검색에서 거의 걸리지 않아 낮췄다([측정](document-ai-measurement.md#낱말-일치-비율)) ④ 출처는 답변이 `[n]` 으로 인용한 근거만 — '자료에 없음' 답변에 무관한 파일이 출처로 붙지 않게
- [x] 프론트: 질문 패널, 출처 클릭 시 파일 열기 — 검색 결과 위 "AI 에게 묻기"(검색어를 질문으로, 누를 때만 전송)
- 후속: 범위 지정·이어 묻기·대화 저장(AI 어시스턴트 화면) — [ai-assistant.md](ai-assistant.md). 검색 결과 위 버튼은 어시스턴트로 질문을 넘긴다

### Phase 4 — 전체 검색 전환
- [x] 파일명 + 본문 검색, 파일 단위 collapse, 하이라이트 — 본문은 OpenSearch(낱말 모두 포함, `collapse: resource_seq`, HTML 이스케이프 + `<em>`), 파일명은 PG 부분 일치(대소문자 무시). 응답 항목에 `contentHighlight`
  - 낱말은 한 청크에 모여 있지 않아도 된다. 모인 파일을 먼저 찾고 `STOWBASE_DOCUMENT_SEARCH_MAX_FILES` 에 자리가 남으면, 가장 드문 낱말이 있는 파일(최대 1,000개) 중 나머지 낱말도 모두 있는 파일을 더한다. 재색인은 필요 없다. 낱말이 하나이거나 10개를 넘으면 더 찾지 않는다. 드문 낱말조차 1,000개 넘는 파일에 있으면 일부가 빠질 수 있다.
  - 2만 파일·20만 청크(nori, 단일 노드)에서 잰 중앙값: 흩어진 낱말 2~3개 검색 28~76ms, 첫 검색 최대 199ms. 앱을 거치지 않고 같은 질의를 OpenSearch 에 직접 보낸 값이다.
- [x] 기존 검색 API 뒤에 토글로 연결(off면 기존 DB 검색) — `GET /api/v1/resources?st=ALL&sk=` 그대로. 본문 매치 파일을 기존 쿼리에 `이름 LIKE OR resource_seq IN (본문 매치)` 로 넘겨 권한·필터·정렬·커서는 기존 쿼리가 맡는다. 토글 `stowbase.document.search.enabled`(+ 테넌트 opt-in), 색인 장애 시 이름 검색으로 내려간다. 본문 매치는 점수 상위 `max-files`(200)개까지

### Phase 5 — 유사 문서
- [x] 파일 대표 벡터 — 색인할 때 청크 벡터 평균(centroid)을 길이 1로 맞춰 FILE 문서 `embedding` 에 둔다(매핑 변경 없음 — 필드는 있었고 비어 있었다). 청크별 비교 후 합치기보다 질의가 kNN 한 번이고 색인은 파일 수만큼만 는다. 대신 주제가 여럿인 긴 문서는 평균이 흐려진다 — '전체적으로 비슷한 문서' 기능이라 받아들인다
- [x] `GET /api/v1/resources/{resourceSeq}/similar` — 기준 파일 보기 권한. 대표 벡터로 FILE 문서 kNN(요청자 권한 필터, 기준 파일 제외는 탐색 중에, 유사도 하한 `min_score`) → PG 권한 재확인 → 상위 `size`(5). 외부 AI 호출 없음(벡터는 색인 때 만들었다). 설정 `stowbase.document.similar.*`
- [x] 기존 색인 이전 — 색인 상태 `embedding_model` 에 색인 형식 판(`#2`)을 함께 남기고, 판이 다르면 색인기가 다시 색인한다. 추출기는 청크가 있는 파일(EXTRACTED·INDEXED)에 extracted 이벤트만 다시 쌓으므로 관리자 '기존 파일 색인'(백필) 한 번으로 채워진다(Tika 재실행 없음, 임베딩은 다시 계산 — text-embedding-3-small 기준 100만 토큰 $0.02). 채워지기 전 파일은 `NOT_INDEXED`
- [x] 추출 방식 변경 — 상태에 본문 형식 판(`text_format`)을 남긴다. 2 = PDF 줄 끝 낱말을 다음 줄과 띄운다(전에는 `548` 과 다음 줄 `Item` 이 `548Item` 으로 붙었다. 한글·한자·가나는 낱말 중간에서도 줄이 바뀌어 붙여 둔다). 3 = 글꼴이 깨져 글자를 대부분 잃은 PDF 를 OCR 로 읽는다. 4 = 글자가 그림이나 도형으로만 있는 쪽을 OCR 로 읽는다. 판이 낮은 PDF 는 백필 한 번으로 Tika 부터 다시 추출·임베딩하고 민감정보도 다시 검사한다. 다시 추출하지 못하면(손상·OCR 로 읽은 스캔본) 있던 본문을 그대로 쓰고, 시간 초과·원본 없음·악성코드 차단이면 다음 백필에서 다시 해 본다. 띄운 자리는 `U+2028` 로 저장해 민감정보 탐지가 띄운 글과 이은 글을 모두 보고, 색인·요약·답변에는 공백으로 바꿔 준다. 백필은 모든 노드를 새 버전으로 바꾼 뒤에 돌린다. 요약·분류는 다시 만들지 않는다(OCR 로 보낸 파일의 요약은 지워, 다시 누르면 새 본문으로 만든다)
- [x] 프론트: 상세 패널 "유사 문서" 탭(요약 탭 옆) — 열면 바로 조회, 누르면 파일 열기, 0.99 이상은 '같은 내용'
- [x] 유사도 하한 `min-similarity` 0.45 — text-embedding-3-small 실측(같은 주제 쌍 0.47~0.82, 다른 주제 쌍 최고 0.45, [측정 문서](document-ai-measurement.md#유사-문서-유사도-분포))

### Phase 6 — 바뀐 점 요약
파일 요약(Phase 2)은 **한 버전의 내용**을, 이것은 **두 버전 사이에 달라진 것**을 정리한다.
- [x] `POST /api/v1/resources/{seq}/versions/compare/summary` — 권한은 버전 비교와 같다(보기 + 다운로드). 버전 비교는 테넌트 설정과 무관하지만, 요약은 글이 외부 AI 로 나가므로 문서 AI 를 켠 테넌트만 된다
- [x] 두 문서가 아니라 버전 비교가 찾은 **바뀐 곳과 그 앞뒤 글만** 보낸다. 바뀐 곳이 없으면 LLM 을 부르지 않는다. 입력 상한(`stowbase.document.summary.max-input-tokens`)을 넘는 뒤쪽 변경은 빼고 `partial` 로 알린다
- [x] 바뀐 곳 뒤의 다음 줄은 보내지 않는다 — 보내면 바뀌지 않은 다음 조항을 바뀌었다고 적었다(gpt-4.1-mini, 표현만 고친 계약서로 4번 중 2번 → 빼고 나서 8번 중 0번)
- [x] 저장하지 않는다. 누를 때마다 다시 비교하고 요약하며, 버전 비교와 같은 분당 횟수 제한을 함께 쓴다
- [x] 프론트: 버전 비교 창의 "AI로 바뀐 점 요약" 버튼 — 문서 AI 가 켜졌고 바뀐 글이 있을 때만 보인다

### 엑셀 버전 비교
버전 비교는 문서 AI 를 켜지 않아도 쓴다. 엑셀(xlsx·xls)은 글이 아니라 칸으로 견준다(`content.docai.compare`).
- [x] 읽기(`WorkbookReader`) — POI 이벤트 API 로 흘려 읽어 화면에 보이는 값만 남긴다. Tika 출력은 빈 행이 있으면 행 번호가 틀어지고 xls 의 TRUE·오류 값이 빠져 쓰지 않는다. 시간·동시 실행 수·글자 수 상한은 본문 비교와 같고, 칸은 50만 개, 시트는 1,000개까지다. 넘으면 `TOO_LARGE`
- [x] 맞추기(`SheetComparer`) — 시트는 이름으로(내용이 같으면 이름만 바꾼 것으로), 열은 담긴 값으로, 행은 순서로 맞춘다. 행이나 열을 끼워 넣어 뒤가 밀린 것은 변경이 아니다. 고친 행은 같은 칸이 가장 많은 행과 짝짓는다
- [x] 응답은 `changes`(글) 대신 `sheets` 에 담는다. 요약에는 칸마다 `시트!B12` 주소를 붙여 보낸다
- 견주지 않는 것: 수식 자체(저장된 결과만), 서식과 서식에 가려 안 보이는 자릿수, 메모, 도형·차트, 머리글·바닥글. 행 순서만 바꾼 것은 지운 행과 더한 행으로 나온다
- 글로 견주는 것: csv, xlsb·Strict·Excel 95 이하, 이름만 엑셀인 파일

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

## 9. 운영 런북 — 디스크 부족

§8 측정 중 실제로 디스크가 차서 Kafka와 OpenSearch가 차례로 멈췄다. 그때 확인한 동작을 바탕으로 정리한다.

### 9-1. 무엇이 어떻게 멈추나

| 컴포넌트 | 증상 | 사용자 영향 |
|---|---|---|
| OpenSearch | 85%(low)부터 새 샤드 배치를 멈춘다. 90%(high)를 넘으면 인덱스 생성이 막히고(`cluster.blocks.create_index`), 색인 bulk가 403 `index_create_block_exception`으로 실패한다. 95%(flood)에서는 인덱스가 `read_only_allow_delete`로 바뀐다. | 업로드·목록·이름 검색은 정상이다. 본문 검색은 빈 결과로 대체되고 이름 검색만 남는다. 새 파일이 검색에 늦게 반영된다. |
| Kafka | 로그 디렉터리 쓰기에 실패하면 그 디렉터리가 오프라인이 되고 브로커가 멈춘다. | relay가 발행에 실패해 outbox가 PG에 쌓인다. 파일 기능은 정상이다. |
| PG | WAL이나 데이터를 쓰지 못하면 쓰기가 멈춘다. 최악의 경우 서버가 내려간다. | **서비스 전체 장애**다. 원본이므로 최우선으로 복구한다. |
| 앱 임시 디렉터리 | 추출기가 원본을 `java.io.tmpdir`에 내려받는다. 파일당 최대 `max-file-size`(50MB) × 추출 동시성만큼 쓰고 끝나면 지운다. | 다운로드 실패 → 재시도 → DLQ |

원칙은 이렇다. **PG가 원본이고 OpenSearch는 파생 인덱스다.** OpenSearch와 Kafka에서 잃은 것은 백필로 다시 만들 수 있다. 하지만 PG는 그렇지 않다.

### 9-2. 감지(알림)

| 지표 | 경고 | 의미 |
|---|---|---|
| 노드 디스크 사용률(볼륨별) | 80% 경고, 85% 긴급 | OpenSearch low watermark에 닿기 전에 알린다 |
| `stowbase_outbox_unpublished` | 5분 이상 증가 | Kafka 발행 실패(브로커 장애) |
| `*.dlq` 토픽 log-end-offset | 0보다 커짐 | 재시도를 다 쓴 처리가 생김(인프라 장애 신호) |
| `stowbase_docai_documents{status="EXTRACTED"}` | 30분 이상 0이 아님 | 색인 단계 정체(OpenSearch 차단 등) |
| docai 컨슈머 랙 | 계속 증가 | 처리 중단 또는 처리량 부족 |

### 9-3. 복구 순서

1. **PG부터 확보한다.**
   - 볼륨을 늘리는 것이 먼저다. **WAL 파일(`pg_wal`)은 절대 손으로 지우지 않는다.**
   - 남아 있는 replication slot이 WAL을 붙잡고 있는지 확인한다. 쓰지 않는 slot은 지운다.
     ```sql
     SELECT slot_name, active, pg_size_pretty(pg_wal_lsn_diff(pg_current_wal_lsn(), restart_lsn)) AS retained
     FROM pg_replication_slots;
     -- 쓰지 않는 slot: SELECT pg_drop_replication_slot('<slot_name>');
     ```
2. **Kafka 공간을 확보하고 브로커를 재시작한다.** 공간이 생겨도 오프라인이 된 로그 디렉터리는 재시작해야 돌아온다.
   - 공간이 급하면 DLQ부터 보관 기한을 줄인다. DLQ의 원인은 PG 상태로 다시 만들 수 있으므로 메시지 자체는 필요 없다.
     ```bash
     kafka-configs.sh --bootstrap-server <broker> --alter --entity-type topics \
       --entity-name stowbase.document.extracted.dlq --add-config retention.ms=86400000
     ```
   - 재시작하면 relay가 쌓인 outbox를 자동으로 발행한다. `stowbase_outbox_unpublished`가 0으로 줄어드는지 확인한다.
3. **OpenSearch 공간을 확보하고 차단이 풀렸는지 확인한다.**
   - 사용률이 watermark 아래로 내려가면 차단은 자동으로 풀리는 것이 기본 동작이다.
   - 풀리지 않았으면 직접 해제한다.
     ```bash
     curl -s localhost:9200/_cluster/settings?flat_settings=true      # 차단 확인
     curl -s -XPUT localhost:9200/_cluster/settings -H 'Content-Type: application/json' \
       -d '{"persistent":{"cluster.blocks.create_index":null}}'
     curl -s -XPUT localhost:9200/stowbase-docs-v1/_settings -H 'Content-Type: application/json' \
       -d '{"index.blocks.read_only_allow_delete":null}'
     ```
   - **공간을 확보하지 못한 채 watermark를 올리거나 차단만 풀지 않는다.** 곧바로 flood stage에 닿는다.
   - 최후의 수단이 있다. OpenSearch 인덱스는 파생물이므로 `stowbase-docs-v1`을 지우고 백필로 다시 만들 수 있다. 그동안 본문 검색과 Q&A는 비어 있다. 용량 추정은 §4-4를 참고한다.
4. **백필로 정체된 문서를 되살린다.** 관리자 > 문서 AI > 백필을 누른다.
   - 이미 처리한 파일은 건너뛴다. 추출만 되고 색인되지 않은(EXTRACTED) 문서는 색인만 다시 하고, 옛 방식으로 추출한 PDF(`text_format` 이 낮음)는 본문부터 다시 만든다.
   - 여러 번 돌려도 안전하다. 측정에서 13,780건 재실행은 대부분 건너뛰기로 즉시 끝났다.
5. **확인한다.**
   - 관리자 화면의 상태별 건수에서 EXTRACTED와 PENDING이 0으로 수렴해야 한다.
   - DLQ에 더 쌓이지 않아야 하고, 컨슈머 랙이 0이어야 한다.

### 9-4. 예방

- **볼륨 분리.** PG, Kafka, OpenSearch를 각자 볼륨에 둔다.
  - 한 볼륨을 공유하면 다른 컴포넌트의 사용량 때문에 OpenSearch watermark가 먼저 걸린다. 측정 환경에서 실제로 그랬다. 호스트 디스크 사용률이 94%라서 인덱스가 작아도 차단됐다.
- **Kafka 보관 기한.**
  - 본 토픽은 이벤트가 ID만 담으므로 브로커 기본값(보통 7일)으로 둔다.
  - DLQ는 코드에서 보관 기간과 용량 상한을 지정한다. 기본값은 `STOWBASE_DOCUMENT_DLQ_RETENTION=3d`, `STOWBASE_DOCUMENT_DLQ_RETENTION_BYTES=256MB`(파티션당)다. 원인 확인용이고 복구는 백필로 하므로 길게 둘 필요가 없다.
  - `spring.kafka.admin.modify-topic-configs=true`라서 이미 있는 DLQ에도 기동할 때 반영된다. 9-3의 `kafka-configs.sh`는 기동 전에 급히 비울 때만 쓴다.
- **outbox 정리.** 발행된 행은 `stowbase.outbox.retention`(기본 3일)이 지나면 매일 04:40 배치가 지운다. Kafka 장애가 길어지면 미발행 행이 PG에 쌓이므로 PG 볼륨에 여유를 둔다.
- **앱 임시 디렉터리.** `java.io.tmpdir` 볼륨은 `max-file-size × extract-concurrency`의 몇 배 이상으로 잡는다.
- **OpenSearch 용량 계획.** 청크 수 × 약 6KB(1536차원) + HNSW 그래프 + replica만큼 잡는다(§4-4). 쓰기 한도(`write-limit`)가 큰 파일 하나가 청크 2,000개 수준까지 될 수 있다.
