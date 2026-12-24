# AI 어시스턴트 C 단계: 자연어 검색

> 선행: [ai-assistant.md](ai-assistant.md) (A 대화형 Q&A · B 어시스턴트 화면, #156 머지). 이 문서는 그 §6 미리보기를 구체화한다.

## 0. 왜, 무엇을

어시스턴트는 지금 **묻기만** 한다. "지난달 김철수가 올린 견적서 찾아줘" 를 넣으면 견적서 내용으로 답을 지어내려 한다. 사용자가 원한 건 **파일 목록**이다.

기존 검색으로 같은 결과를 얻으려면 검색어 `견적서` + 소유자 필터 + 기간 필터 + 형식 필터를 직접 골라야 한다. 필터는 이미 다 있다(`ResourceSearchCommand`). 없는 건 **문장 → 필터** 변환뿐이다.

| | 하는 일 | LLM |
|---|---|---|
| 의도 판단 | 이 문장이 "찾기" 인가 "묻기" 인가 | O |
| 조건 추출 | 검색어·형식·소유자·기간·정렬 | O |
| 조건 해석 | "지난달" → 날짜, "김철수" → 사용자 ID | **X (서버)** |
| 검색 | 권한·필터·정렬·본문 매치 | **X (기존 검색 그대로)** |

원칙: **LLM 은 인자만 만든다.** 날짜 계산, 사람 찾기, 권한 판단, 검색 실행은 전부 서버의 결정적인 코드가 한다. 그래서 오해석이 나도 결과는 항상 "요청자가 기존 검색으로 볼 수 있는 파일" 안에 있고, 오해석은 칩으로 드러나 한 번에 고칠 수 있다(§5).

### 범위 밖 (이번에 안 함)
- 쓰기 동작(이동·공유·삭제). 도구는 읽기 전용만 둔다. 쓰기 도구는 확인 UI 설계 없이는 추가하지 않는다.
- 폴더 **이름**으로 범위 지정("영업팀 폴더에서"). 이름 → 폴더 해석이 모호하다. 범위는 지금처럼 칩(우클릭 진입)으로만 정한다.
- 의미(벡터) 검색. 측정 후 C4 에서 판단한다(§8).

## 1. 흐름

```
질문 ─▶ 라우터(LLM 1회, tool calling, 실행은 하지 않음)
          ├─ searchFiles(criteria)  ─▶ 조건 해석(서버) ─▶ 기존 검색 ─▶ status=FILES
          └─ askDocuments(question) ─▶ A 단계 Q&A(근거 검색 + 답변 LLM) ─▶ status=ANSWERED/NO_SOURCES
```

### 1-1. 라우터 = 의도 판단 + 조건 추출 + 질문 재작성

- Spring AI tool calling 으로 도구 두 개(`searchFiles`, `askDocuments`)의 스키마를 주고, `toolChoice=required` 로 **반드시 둘 중 하나를 고르게** 한다(잡담에도 텍스트로 답하지 않는다).
- `internalToolExecutionEnabled=false`: Spring AI 가 도구를 자동 실행해 결과를 다시 LLM 에 넣는 루프를 쓰지 않는다. 고른 도구와 인자만 꺼내 서버가 실행한다.
  - 검색 결과(파일 이름·소유자)가 LLM 으로 나가지 않는다. 외부 전송이 줄고, 파일 이름에 심은 프롬프트 인젝션이 들어갈 자리도 없다.
  - 검색 경로는 LLM 1회로 끝난다. 결과 목록이 곧 응답이다(요약 문장을 만들려고 2회째를 부르지 않는다).
- `askDocuments(question)` 의 `question` 은 **이어 묻기를 풀어 쓴 독립 질문**이다. A 단계의 재작성(`QuestionCondenser`)을 라우터가 겸한다. 그래서 묻기 경로의 LLM 횟수는 A 와 같다(라우터 + 답변). 단, A 는 첫 턴에 재작성을 건너뛰었으므로 **첫 턴 묻기는 1회 늘어난다**(§7 비용).
- 라우터 입력: 시스템 프롬프트(도구 설명, 오늘 날짜·요일·시간대) + 앞선 턴(A 와 같은 `history-turns` 3, 답변은 `history-answer-chars` 600 자로 자르고 출처 표시 제거) + 질문.
  - 앞선 턴이 `FILES` 면 답변 자리에 **조건 요약과 건수만** 넣는다("[검색] 견적서 · 소유자 김철수 · 2026-11-01~2026-11-30 → 7건"). 파일 이름은 넣지 않는다.

### 1-2. 도구 스키마

```java
/** LLM 이 채우는 인자 — 전부 선택. 해석·검증은 서버(§2) */
record SearchFilesArgs(
    String keyword,              // 이름·본문에 들어갈 짧은 낱말(조사·"파일"·"찾아줘" 제외), 예: "견적서"
    FileType fileType,           // DOCUMENT | SPREADSHEET | PRESENTATION | PDF | IMAGE | NOTE
    ResourceType resourceType,   // FILE | FOLDER ("폴더 찾아줘")
    String owner,                // 사람 이름 또는 이메일, 직함·호칭 제외("김철수 과장님" → "김철수"). 본인은 "ME"
    Period period,               // TODAY | YESTERDAY | THIS_WEEK | LAST_WEEK | THIS_MONTH | LAST_MONTH | THIS_YEAR | LAST_YEAR | LAST_N_DAYS | RANGE
    Integer days,                // period=LAST_N_DAYS
    String from, String to,      // period=RANGE, yyyy-MM-dd ("3월에" → 2026-03-01~2026-03-31)
    ResourceSortField sortBy,    // "제일 큰" → SIZE, "최근" → UPDATE
    SortOrder sortOrder
    boolean refinePrevious       // "그중에 PDF만" — 직전 검색 조건 위에 덮어쓴다(§4). 직전 찾기가 대화에 있을 때만 스키마에 있다
) {}

record AskDocumentsArgs(
    String question              // 앞선 대화 없이 이해되는 질문
    Boolean onPreviousResults    // "그중에 제일 비싼 거 얼마야?" — 직전 검색 결과를 근거 범위로(§4). 위와 같이 조건부
) {}
```
- 인자는 필드마다 따로 읽는다(`SearchFilesArgs.from(JsonNode)`). 모르는 enum·형식이 틀린 값 하나는 그 필드만 버리고 나머지는 쓴다.

- 상대 기간은 **LLM 이 날짜를 계산하지 않고** `period` 로만 고른다. 날짜 계산은 서버가 `StowbaseTime.zone()`(기본 Asia/Seoul) 기준으로 한다. 같은 말 → 같은 날짜, 테스트 가능. 절대 기간("3월", "작년 10월")만 `RANGE` 로 날짜를 받는다(연도가 없으면 "오늘 기준 가장 최근 과거" 로 쓰라고 지시).
- 기존 필터와 맞춘다. 형식은 하나(`FileType`), 기간은 **수정일**(`update_date`, 기존 검색과 같음). "올린(등록일)" 과 "수정한" 은 구분하지 않는다. 기존 검색에 등록일 필터가 없어서다. 칩에는 "수정일" 로 표시해 오해하지 않게 한다.

## 2. 조건 해석 (서버, 결정적)

`CriteriaResolver` 가 `SearchFilesArgs` → `FileSearchCriteria`(해석 결과) 로 바꾼다. 무효한 값은 **버리고 칩에 남기지 않는다**(검색은 계속).

| 인자 | 해석 | 실패 시 |
|---|---|---|
| keyword | strip, 100자 상한, 공백만이면 null | — |
| period | `[from, to]` LocalDate. THIS_WEEK 는 월요일 시작. LAST_N_DAYS 는 1~3650, 오늘 포함 | 버림 |
| from/to | yyyy-MM-dd 파싱, from ≤ to, 미래는 오늘로 자름 | 버림 |
| owner | `ME`(나·내·저·제) → 요청자. 그 외: **같은 테넌트** 사용자(ACTIVE·INACTIVE) 중 이름·ID 일치 → 없으면 이름 포함·ID 앞부분 일치, 최대 5명 | 0명이면 칩 "김철수 — 일치하는 사용자 없음" + 결과 0건(조건을 몰래 빼지 않는다) |
| 기타 enum | 스키마 enum 그대로 | 버림 |
| 정렬 | 말하지 않았으면 `UPDATE DESC`, 방향만 빠지면 크기·날짜는 DESC·이름은 ASC | — |

- 소유자 조회 범위는 공유 대화상자의 사용자 검색과 같다(같은 테넌트). 다른 테넌트 사용자는 이름이 같아도 나오지 않는다.
- 동명이인(2~5명)은 **모두 넣어 검색**하고(`owner IN`), 칩에 "김철수 외 1명" 으로 보여 준다. 칩을 펼쳐 한 명만 남길 수 있다(§5). 되묻기 턴을 따로 두지 않는다. 한 번에 결과를 보여 주고 좁히는 편이 빠르다.

## 3. 검색 실행 — 기존 검색 그대로

`FileSearchCriteria` → `ResourceSearchCommand.builder()`(MCP 도구 어댑터와 같은 조립) → `ResourceUseCase.search(command, requestUserSeq)` with `searchType=ALL`.

- 권한·휴지통 제외·공유 받은 파일 포함·정렬·커서·본문 매치(`이름 LIKE OR resource_seq IN 본문 후보`)·하이라이트·검사 결과 표시가 검색창과 **완전히 같다.** 어시스턴트 전용 검색 쿼리를 만들지 않는다.
- 한 턴에 **첫 페이지 20건**만 보여 준다. 나머지는 "검색 화면에서 모두 보기" 링크로 기존 검색 화면에 넘긴다(`/search?st=ALL&sk=&ft=&rt=&oi=&sd=&ed=&sb=&so=`, 이미 있는 쿼리 파라미터). 소유자가 여러 명이면 `oi` 는 빼고 넘기고 화면에 그렇게 알린다.
- 정렬을 말하지 않았으면 `UPDATE DESC`(최근 수정 순). 검색창 기본(이름 순)과 다르다. "찾아줘" 는 보통 최근 것을 찾는 말이라서다.

### 3-1. 기존 검색에 더하는 것 (작게)

| 변경 | 이유 |
|---|---|
| `ResourceSearchCommand`·`ResourceListQuery` 에 `ownerIds: List<String>` (기존 `ownerId` 와 함께 오면 둘 다 만족) | 동명이인 `owner IN` |
| `ResourceListQuery` 에 `within: Set<PartitionKey>` → 전체 검색 조건에 `(user_seq, resource_seq) IN (범위 하위 트리)` (재귀 CTE, `shared_recursive` 와 같은 방식) | 범위가 있는 대화에서 검색도 범위 안으로 |

검색창 동작은 바뀌지 않는다(두 필드 모두 웹 요청에는 없다).

### 3-2. 의존 방향

어시스턴트 서비스는 포트(`FileSearchPort`)만 알고, 어댑터(`ResourceFileSearchAdapter`)만 drive 의 `ResourceUseCase` 를 부른다.

```
docai.assistant.search  FileSearchPort.search(requestUserSeq, FileSearchCriteria, within, size) → List<FileHit>
docai.assistant.search  ResourceFileSearchAdapter implements FileSearchPort  (command 조립 + ResourceUseCase.search)
```
소유자 조회(`AssistantUserDirectory`)는 포트 없이 jOOQ 저장소 하나로 둔다. 대화 저장소처럼 `tb_user` 를 읽기만 하고 순환이 없다.

## 4. 이어 묻기

| 직전 | 이번 | 라우터 | 서버 |
|---|---|---|---|
| FILES | "그중에 PDF만" | `searchFiles(fileType=PDF, refinePrevious=true)` | 직전 조건 + 이번 조건(이번 값이 덮어씀)으로 다시 검색 |
| FILES | "그중에 제일 비싼 견적이 얼마야?" | `askDocuments(onPreviousResults=true)` | 직전 결과 중 **지금도 볼 수 있는 파일**(최대 `max-scope-resources` 20)을 이번 턴의 근거 범위(`SearchScope.within`)로 Q&A |
| ANSWERED | "이거 쓴 사람 다른 문서도 찾아줘" | `searchFiles(owner=...)` | 라우터가 앞선 답변에서 이름을 읽어 인자로 |
| 아무거나 | 조건과 상관없는 새 요청 | `refinePrevious=false` | 새 검색 |

- 직전 조건·결과는 저장된 턴(§6)에서 읽는다(최근 `qa.history-turns` 턴 안의 마지막 FILES 턴). 화면이 보내지 않는다(조작 방지).
- 병합(`CriteriaResolver.refine`): 직전 조건을 다시 검증한 뒤(소유자는 테넌트 재확인) 이번에 말한 것만 덮어쓴다.
  - keyword·fileType·resourceType 은 필드별로, 소유자(이름+후보)·기간(라벨+날짜)·정렬(기준+방향)은 묶음으로 바꾼다. 방향만 말하면("오래된 것부터") 기준은 그대로 둔다.
  - 조건을 빼는 말("PDF 말고 전부")은 받지 않는다 — 칩 ✕ 가 그 역할이다.
  - `refinePrevious=true` 인데 직전 FILES 턴이 없으면(잘려 나갔거나 처음) 이번 인자만으로 새 검색.
- `onPreviousResults` 범위는 직전 결과의 리소스(중복 제거, 최대 `max-scope-resources`)다. Q&A 가 권한을 다시 걸러 지금 못 보는 파일은 빠진다. 직전 FILES 턴이 없으면 대화 범위. 직전 찾기가 0건이면 LLM 없이 NO_SOURCES — 대화 범위 전체로 넓혀 엉뚱한 문서로 답하지 않는다.
- 두 표시와 그 안내는 **대화에 직전 찾기(`[file search: …]`)가 있을 때만** 라우터에 준다. 인자 두 개를 늘리기만 해도 일반 질문 2건("회의록에서 결정된 사항 정리해줘" 등)이 찾기로 기울었다(§8 측정). 그 밖의 요청은 C3 이전과 같은 요청이고, 시스템 프롬프트(캐시되는 앞부분)는 늘 같다.
- 대화 범위(칩)가 있으면 검색·묻기 모두 그 범위 안이다. `onPreviousResults` 범위는 대화 범위와 **교집합**이 아니라 대화 범위 안에서 나온 결과이므로 자동으로 그 안이다.

## 5. 조건 칩 — 오해석 교정

FILES 턴 위에 해석한 조건을 칩으로 보여 준다.

```
[🔤 견적서 ✕] [📄 PDF ✕] [👤 김철수 외 1명 ▾ ✕] [📅 수정일 11/1~11/30 ✕] [↓ 최근 수정 순]
```

- 칩을 지우거나(✕) 소유자를 한 명으로 고르면 **LLM 없이** 그 조건으로 다시 검색해 새 턴을 만든다.
  - `POST /conversations/{seq}/turns` body `{criteria: {...}}` (question 없음). 서버는 라우터를 건너뛰고 §2 검증(소유자는 userId 로 받아 테넌트 재확인) → §3 검색.
  - 턴의 `question` 은 서버가 만든 설명("조건 변경: PDF 제외").
- 비용 0, 지연 = 검색 시간. 잘못 해석해도 다시 묻지 않고 한 번에 고친다. 칩 제거율은 오해석 지표로 쓴다(§8).

## 6. 저장 (V16)

```sql
ALTER TABLE tb_ai_turn
  ADD COLUMN criteria jsonb,                    -- FILES 턴의 해석된 조건(재검색·refinePrevious 재료). 그 외 NULL
  ADD COLUMN files    jsonb NOT NULL DEFAULT '[]';  -- [{"ss":3,"resourceSeq":10,"name":"견적서_A.pdf","type":"FILE"}] 첫 페이지 스냅샷
```

- `status` 에 `FILES` 추가(varchar 라 DDL 없음). `search_question` 에는 조건 요약을 넣는다(NOT NULL 유지).
- `files` 는 출처(`sources`)와 같게 다룬다. 대화를 열 때 **지금 권한을 다시 확인**해 `available` 을 붙이고, 볼 수 없게 된 파일은 이름 대신 "볼 수 없는 파일" 로 보여 준다. 목록을 다시 검색하지는 않는다(그때 본 것을 그대로).
- 조건의 소유자는 `userId` + 표시 이름으로 저장한다.
- 보존 기간·사용자 삭제 정리는 행 단위라 그대로 따라간다.

## 7. API · 응답

엔드포인트는 그대로(A 의 대화 API). 바뀌는 것:

| | 변경 |
|---|---|
| `POST /conversations`, `POST /{seq}/turns` | body 에 `criteria`(칩 재검색용, `question` 과 둘 중 하나) |
| 턴 응답 | `status=FILES`, `criteria`, `files`. "모두 보기" 링크는 화면이 `criteria` 로 만든다 |

```json
{
  "turnSeq": 21,
  "question": "지난달 김철수가 올린 견적서 찾아줘",
  "searchQuestion": "견적서 · FILE · 김철수 · 2026-11-01~2026-11-30",
  "status": "FILES",
  "answer": null,
  "criteria": {
    "keyword": "견적서",
    "fileType": null,
    "resourceType": "FILE",
    "owners": [{"userId": "cs.kim@acme.com", "name": "김철수"}],
    "ownerQuery": "김철수",
    "modifiedFrom": "2026-11-01", "modifiedTo": "2026-11-30", "period": "LAST_MONTH",
    "sortBy": "UPDATE", "sortOrder": "DESC"
  },
  "files": [{"ss": 7, "resourceSeq": 501, "name": "견적서_A사.xlsx", "resourceType": "FILE", "ext": "xlsx",
             "ownerName": "김철수", "updateDate": "2026-11-20T02:10:00Z", "sizeByte": 18233,
             "contentHighlight": "…<em>견적서</em> 합계…", "available": true}],
  "createdDate": "2026-12-13T10:00:00Z"
}
```

- 토글: LLM 제공자(서버) + 문서 AI 설정(테넌트) + **`stowbase.document.assistant.search.enabled`(기본 false, `STOWBASE_ASSISTANT_SEARCH_ENABLED`)**. 꺼져 있으면 라우터를 쓰지 않고 A 동작 그대로(모든 질문 = 묻기), 칩 재검색은 503. 단계적으로 켠다.
- `stowbase.document.assistant.search.*`: `router-model`(비우면 Q&A 모델, `STOWBASE_ASSISTANT_ROUTER_MODEL`), `router-max-output-tokens`(300), `results`(20), `max-owners`(5). 조건 추출은 작은 모델로 충분한지 §8 에서 잰다.
- 임베딩 제공자가 `hash`(외부 호출 없음)면 라우터는 늘 묻기를 고른다(`AssistantRouter.NONE`). 칩 재검색은 LLM 이 없어 그대로 동작한다.

### 실패와 폴백

| 상황 | 동작 |
|---|---|
| 라우터 LLM 실패·시간 초과·도구 미선택 | A 경로로(원래 질문, 재작성은 Q&A 가). `llmFailed("assistant-route")` · `stowbase.docai.assistant.route{route=none}` |
| 검색 인자가 전부 무효(빈 조건) | 검색하지 않고 묻기로 넘긴다. 전체 목록을 "결과" 로 보여 주지 않는다 |
| 검색 0건 | `status=FILES`, `files=[]`. 화면이 "조건을 줄여 보세요" + 칩 |
| 색인(OpenSearch) 장애 | 기존 검색과 같다(본문 매치 없이 이름 검색) |

## 8. 비용 · 지연 · 측정

| 경로 | LLM 호출 | 추정 토큰(입력/출력) | 지연 |
|---|---|---|---|
| 찾기 | 라우터 1 | ~900 / ~80 (도구 스키마가 대부분) | 0.7~1.5 s + 검색 수십 ms |
| 묻기(첫 턴) | 라우터 1 + 답변 1 | A 대비 +900 / +60 | A 대비 +0.7~1.5 s |
| 묻기(이어서) | 라우터 1 + 답변 1 | A 와 거의 같음(재작성을 대체) | A 와 같음 |
| 칩 재검색 | 0 | 0 | 검색 시간 |

- 시스템 프롬프트·도구 스키마를 앞에, 날짜·대화를 뒤에 둔다. 앞부분이 고정이라 제공자 쪽 프롬프트 캐시가 맞기 쉽다.
- 첫 턴 묻기의 추가 비용이 문제면, 대화 시작을 "찾기 / 묻기" 탭으로 고르게 하는 대안이 있다. 측정 전에는 하지 않는다(입력 하나가 이 화면의 요점).

### 측정 (켜기 전에)

- **평가 세트** `StowbaseAPI/src/test/resources/assistant/route-eval.jsonl`: 90문항. 찾기 50, 묻기 20, 이어 묻기 10(찾기 5·묻기 5), C3 10(이어 찾기 5·새 검색 1·직전 결과에 묻기 3·새 질문 1)이고, 영어 4문항이 섞여 있다. 기준일은 2026-12-16(수)로 고정한다.
  - 직전 찾기가 있는 문항은 `previous`(직전 인자)를 둔다. 모델이 `refinePrevious` 를 고르면 서버처럼 그 위에 덮어쓴 뒤 채점한다 — 이어 찾기를 놓쳐도(조건 빠짐), 새 검색에 직전 조건을 끌고 와도 틀린다.
  - 묻기의 `onPreviousResults` 는 기대값이 있는 문항만 본다.
  - 기대값이 없는 필드는 비어 있어야 한다(지어내지 않기). 배열은 허용값 목록이고(null 포함 가능), `"*"`는 채점하지 않는다.
  - 서버가 해석하는 값으로 채점한다.
    - 인자는 `SearchFilesArgs.normalized()`를 거친 값을 본다.
    - 기간은 라벨이 아니라 `CriteriaResolver.dateRange()`로 계산한 날짜 범위를 비교한다. "올해"가 RANGE 1/1~오늘이든 THIS_YEAR든 같다.
    - 수정일 내림차순 정렬은 기본값이라 비운 것과 같다.
  - 묻기 이어 묻기는 라우터가 풀어 쓴 질문에 `mustContain` 낱말이 모두 들어 있어야 한다.
  - 단위 테스트는 가짜 `ChatModel` 로 서버 쪽(해석·검색·저장·폴백)만 결정적으로 검증한다.
  - 실제 모델 평가는 `AssistantRouteEvalTest`(`@Tag("llm-eval")`)다. `-Dllm.eval=true`일 때만 돌고 `test`·CI에서는 건너뛴다.
    - 실행: `OPENAI_API_KEY=… ./gradlew assistantRouteEval [-Dllm.eval.models=gpt-4.1-mini,gpt-4.1]`
    - 결과: `build/reports/llm-eval/assistant-route-{model}.md`(지표·지연·토큰·실패 표). 목표에 못 미치면 실패한다.
- 목표: 도구 선택 정확도 ≥ 95%, 조건 필드 정확도 ≥ 90%(필드별), 기간 해석 100%, 이어 묻기 재작성 ≥ 90%.

#### 측정 결과 (2026-12-13)

첫 측정(`gpt-4.1-mini`, 초기 프롬프트)에서는 도구 선택 90%, 정렬 57%, 기간 87%, `resourceType` 80%로 목표에 못 미쳤다. 실패를 세 종류로 나눠 고쳤다.

| 실패 | 조치 |
|---|---|
| 묻기를 찾기로 보냄("재택근무 규정 알려줘", "안녕") | 시스템 프롬프트: 내용을 묻는 질문은 문서·사람·기간을 말해도 묻기이고, 인사도 묻기다. 평가 문항과 다른 예시를 쓴다 |
| 주제로 형식을 추측함(보고서 → DOCUMENT), 팀을 소유자로 넣음, "최근" → 7일, "4분기" → 작년 전체 | 도구 필드 설명에 규칙을 넣었다. "내" → ME, "최근" → 정렬은 시스템 프롬프트에 올렸다(필드 설명만으로는 지키지 않았다) |
| period 를 비우고 days·날짜만 줌, 말하지 않은 "파일만"(FILE), 키워드에 확장자("csv") | 서버에서 결정적으로 보정한다: `SearchFilesArgs.normalized()` — days → LAST_N_DAYS, 날짜 → RANGE, FILE 은 버리고 FOLDER 만, 확장자뿐인 키워드는 버린다 |

최종 프롬프트 결과(80문항):

| 모델 | 도구 | keyword | fileType | resourceType | owner | 기간 | 정렬 | 재작성 | p50 / p95 | 입력 토큰 |
|---|---|---|---|---|---|---|---|---|---|---|
| **gpt-4.1-mini** (2회 동일) | 97.5% | 98.2% | 98.2% | 100% | 96.4% | 100% | 100% | 100% | 0.87 / 1.8 s | ~1,010 |
| gpt-4.1 | 100% | 98.2% | 100% | 100% | 100% | 98.1% ❌ | 100% | 100% | 0.60 / 0.96 s | ~1,010 |
| gpt-4o-mini (직전 프롬프트) | 98.8% | 100% | 98.1% | 100% | 96.3% | 86.5% ❌ | 100% | 80% ❌ | 0.82 / 1.1 s | ~980 |

- **라우터 모델은 `gpt-4.1-mini`**(Q&A 기본 모델과 같음, `router-model` 은 비워 둔다). 두 번 돌려 실패 5건이 같았다. 즉 결과가 안정적이다.
  - `gpt-4.1` 도 목표에 가깝다. "11월"을 최근 30일로 한 번 틀려 기간 100%를 못 채웠다. 값이 약 5배라 바꿀 이유가 없다.
- 남은 실패(`gpt-4.1-mini`):
  - 내용을 묻는데 찾기로 감 2건: "한빛상사 계약 만료일 알려줘", "김철수 과장이 작성한 보고서 내용 요약해줘". 이때는 답 대신 관련 파일 목록이 나온다. 틀려도 안전한 쪽이다.
  - "제일 오래된 계약서" → DOCUMENT. 칩으로 지울 수 있다.
  - "이번 달에 올린 워드" → ME. 주어가 생략된 말이라 애매하다.
  - "마케팅팀 폴더" → 소유자 "마케팅팀". "일치하는 사용자 없음" 칩이 뜨고 0건이 되며, 칩을 지우면 된다.
- `gpt-4.1-nano` 는 OpenAI 지원이 끝나 404가 났다.
- `gpt-5.x` 는 처음에 `max_tokens` 를 거부해(400) 평가하지 못했다. 이후 `ChatCallOptions` 가 모든 문서 AI 호출(요약·Q&A·라우터)을 `max_completion_tokens` 로 보내게 고쳐 평가했다(90문항, 2026-12-15).
  - 추론 모델(gpt-5.5 기본)은 `temperature` 를 거부하므로 `STOWBASE_DOCUMENT_CHAT_REASONING_EFFORT=none` 으로 둔다.

  | 모델 | 도구 | 기간 | 그 밖 필드 | 실패 | p50 / p95 |
  |---|---|---|---|---|---|
  | gpt-5.4-mini | 100% | 100% | 100% | 0 | 0.73 / 1.2 s |
  | gpt-5.5 (`reasoning_effort=none`) | 100% | 100% | 100% | 0 | 1.21 / 1.8 s |
  | gpt-5.4-nano | 98.9% | 94.9% ❌ | 96.7~100% | 9 | 0.89 / 1.3 s |

  - 라우터만 보면 gpt-5.4-mini 가 gpt-4.1-mini 보다 정확하고 빠르다. 다만 모델 설정(`STOWBASE_DOCUMENT_CHAT_MODEL`)은 요약·Q&A 와 같이 쓰므로, 바꿀지는 그쪽 품질을 재고 정한다(docs/design/document-ai-measurement.md).
- **C3 추가 후(90문항, 2026-12-14, `gpt-4.1-mini` 2회)**: 도구 97.8% / 96.7%, keyword 98.4%, fileType 100% / 98.4%, resourceType 100%, owner 96.7%, 기간 100%, 정렬 100%, `onPreviousResults` 100%, 재작성 100%, p50 0.85 s, 입력 ~1,055 토큰. C3 10문항은 두 번 모두 맞았고, 남은 실패는 위 기준선과 같은 문항이다.
  - 처음에는 C3 안내를 시스템 프롬프트에, 표시 인자를 늘 스키마에 뒀더니 도구 93~95%로 떨어졌다("회의록에서 결정된 사항 정리해줘", "지난달 회의에서 무슨 얘기 나왔어?" → 찾기, "올해 가장 큰 프레젠테이션" 기간 누락). 프롬프트 문구를 바꿀 때마다 다른 경계 문항이 뒤집혀, 직전 찾기가 있을 때만 주는 구조로 바꿨다(§4).
- 비용: 찾기 한 번 = 라우터 1회 ≈ 입력 1,000 + 출력 26 토큰. 묻기는 A 대비 같은 만큼 늘지만, 이어 묻기는 재작성 호출을 대신하므로 늘지 않는다.
- 운영 지표: `stowbase.docai.assistant.route{route}`(searchFiles·askDocuments·none), `stowbase.docai.llm.*{type=assistant-route}`, 칩 재검색률(= 오해석 대리 지표, 턴 저장값으로 집계), FILES 0건 비율.
- C4(의미 검색) 판단 기준: FILES 0건이면서 이어서 같은 뜻을 다른 말로 다시 묻는 비율. 높으면 `topic` 인자 + 청크 kNN(`nearestChunks`) 후보를 `resource_seq IN` 에 더하는 방식으로 넣는다(본문 매치와 같은 자리, 권한은 PG 가 다시 확인).

## 9. 보안 정리

- LLM 이 만든 것은 **인자뿐**이다. 실행 주체는 요청자, 실행 코드는 검색창과 같다. 오해석·인젝션의 최악은 "요청자가 볼 수 있는 파일 중 엉뚱한 목록" 이다.
- 도구는 읽기 전용 두 개뿐. 쓰기 도구가 생기면 이 문서를 다시 연다.
- 라우터로 나가는 것: 질문, 앞선 질문, 앞선 답변(잘라서), 앞선 검색의 조건 요약. 파일 이름·본문·사용자 목록은 나가지 않는다.
- 소유자 해석은 같은 테넌트 안. 칩에 보이는 이름은 그 테넌트 사용자 검색으로 볼 수 있는 정보 이상이 아니다.
- 칩 재검색(`criteria` 직접 입력)은 LLM 을 거치지 않을 뿐 같은 검증·권한을 탄다. 소유자는 userId 로 받아 테넌트를 다시 확인한다.

## 10. 화면

- FILES 카드(`AssistantFiles`): 아이콘·이름·소유자·수정일·크기, 본문 하이라이트가 있으면 한 줄. 누르면 파일 미리보기 / 폴더 열기(기존 동작). 우클릭 메뉴는 두지 않는다(검색 화면에서 하면 된다). 아래에 "검색 화면에서 모두 보기".
- 조건 칩(`CriteriaChips`): §5. 지난 턴의 칩도 누를 수 있다(그 조건에서 새 턴).
- 빈 대화 화면 예시 문장: "지난주에 수정한 엑셀", "김철수가 올린 계약서", "작년 4분기 보고서 중 가장 큰 파일".
- 입력창 안내 문구를 "질문하거나 파일을 찾아 보세요" 로 바꾼다.

## 11. 코드 구조

```
docai.assistant.route   AssistantRouter(port) → Route (sealed)
                          Route.Search(args, usage, model) | Route.Ask(question, usage, model) — 실패는 예외, 서비스가 Ask(null) 로 내려간다
                        ChatModelAssistantRouter — tool 스키마는 args record 에서, toolChoice=required, 자동 실행 끔
                        AssistantRouter.NONE — 항상 Ask(원래 질문) (토글 꺼짐·hash 제공자)
docai.assistant.search  SearchFilesArgs · Period · FileSearchCriteria · CriteriaResolver(Clock 주입) · FileSearchPort · FileHit
                        AssistantUserDirectory(jOOQ, 같은 테넌트)
docai.assistant         AssistantService.ask — route 를 switch 로 나눠 search / qa, 저장은 지금처럼 한 트랜잭션
                        Turn(+criteria, files) · AssistantViews.FileView(지금 권한)
docai.qa                QaQuery 에 searchQuestion(라우터가 풀어 쓴 질문 — 있으면 재작성 건너뜀)
docai.assistant.search  ResourceFileSearchAdapter
application.resource    ResourceSearchCommand/ResourceListQuery(+ownerIds, within)
```

## 12. 구현 단계

### C1 — 백엔드: 라우터 + 찾기
- [x] `SearchFilesArgs`·`AskDocumentsArgs`·`Route`, `ChatModelAssistantRouter`(+ 프롬프트), `NONE`
- [x] `CriteriaResolver`(기간·소유자·검증) + 테스트(기간 경계: 주 시작, 월말, 연 경계, 시간대)
- [x] `AssistantUserDirectory`(테넌트 한정, 동명이인 5명)
- [x] `ResourceSearchCommand`·`ResourceListQuery` `ownerIds`·`within` + 전체 검색 조건 + 리포지토리 테스트
- [x] `FileSearchPort` / `ResourceFileSearchAdapter`
- [x] V16(`criteria`, `files`) + jOOQ 재생성, `Turn`·`FileView`(권한 재확인)
- [x] `AssistantService` 분기, `QaQuery.searchQuestion`, 폴백, 칩 재검색(`criteria` body)
- [x] 토글 `assistant.search.enabled`·`router-model`, 지표
- [x] 통합 테스트: 찾기 E2E(칩 재검색 → 실제 전체 검색·본문 매치 → 저장 → 조회 시 권한 재확인), 타 테넌트 동명이인 미노출
  - 라우터 경로는 가짜 `ChatModel`·가짜 라우터로 단위 테스트. 실제 모델 확인은 측정 단계에서

### C2 — 화면
- [x] `AssistantFiles` 카드, `CriteriaChips`(제거·소유자 고르기 → 재검색), "모두 보기" 링크
  - 마지막 조건 칩은 지울 수 없다(빈 조건은 서버가 거절). 정렬 칩은 기본(수정일 내림차순)이 아닐 때만 보이고 지우면 기본으로
  - "모두 보기": 검색 화면은 소유자 한 명·범위 없음만 받는다 — 소유자가 여럿이거나 대화 범위가 있으면 빠지는 조건을 링크 옆에 알린다
- [x] 빈 화면 예시·입력 안내, i18n(ko/en/es) — `GET /config` 의 `assistantSearchStatus`(문서 AI && 찾기 토글)가 true 일 때만
- [x] Playwright(모의 API) 확인 — 칩 제거·동명이인 선택 요청 body, 0건 문구, 마지막 칩 고정, 검색 화면 쿼리, 모바일, 파일 미리보기

### C3 — 이어 묻기
- [x] `refinePrevious`(조건 병합), `onPreviousResults`(직전 결과 → Q&A 범위) — 저장된 직전 FILES 턴에서 읽는다
- [x] 라우터 history 에 FILES 조건 요약(`[file search: 요약 -> N files]`), 이 표시가 있을 때만 C3 안내·인자를 준다
- [x] 평가 세트 C3 10문항 + 병합 시뮬레이션 채점 — `gpt-4.1-mini` 목표 통과
- [x] 칩 재검색 턴은 빈 질문으로 저장한다(사용자가 친 말과 구분). 화면은 "조건을 바꿔 다시 찾기", 대화 제목·라우터 맥락은 조건 요약

### 측정
- [x] 평가 세트 80문항(C3 후 90문항) + `llm-eval` 테스트(`./gradlew assistantRouteEval`) — `gpt-4.1-mini` 목표 통과(위 측정 결과)
- [ ] 토글 켜기(`STOWBASE_ASSISTANT_SEARCH_ENABLED=true`) — 운영 판단
- [ ] 운영 지표 2주 → C4(의미 검색) 여부 결정
