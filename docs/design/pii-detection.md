# 민감정보(개인정보) 탐지와 공유 경고

> 작성: 2026-12-12. 기준 main `1df9232`(악성코드 Phase 2 머지 직후).
> 문서 AI가 이미 뽑아 둔 본문(PG 청크)에서 주민등록번호·카드번호 같은 개인정보를 찾는다. 그런 파일을 회사 밖이나 링크로 공유하려 하면 경고하거나 막는다.

## 0. 결정 사항

| 항목 | 결정 | 이유 |
|---|---|---|
| 엔진 | **자체 Java 탐지기**(정규식 + 검증 규칙). 유형마다 `PiiPattern` 구현 하나 | 한국 형식(주민·외국인·운전면허·여권·계좌)과 검증 규칙(체크섬, 날짜, Luhn)을 직접 다뤄야 한다. 파일이 밖으로 나가지 않는다. 의존성이 없다 |
| 대안 | Microsoft Presidio(Python 서비스, 한국 형식이 약함), Google Cloud DLP(본문이 밖으로 나감) | 둘 다 설치형 배포와 맞지 않는다. 필요하면 `PiiDetector` 포트 뒤에 붙인다 |
| 입력 | 문서 AI의 추출 본문 `tb_document_chunk`(PG). 원본 파일을 다시 읽지 않는다 | Tika를 다시 돌리지 않는다. 형식 지원 범위·크기 상한은 문서 AI와 같다 |
| 시점 | 비동기. `stowbase.document.extracted`를 새 컨슈머 그룹 `stowbase-pii-scan`으로 받는다 | 업로드를 늦추지 않는다. 색인기(임베딩)와 서로 막지 않는다 |
| 저장 | 유형별 **건수**와 등급만 남긴다. **찾은 값은 저장하지 않는다** | 탐지 결과 테이블이 그 자체로 개인정보 모음이 되면 안 된다 |
| 쓰는 곳 | ① 목록·상세 '민감정보' 표시 ② 회사 밖으로 나가는 공유(전체 공개 링크, 다른 테넌트 사용자) 때 경고(또는 차단) ③ 관리자 화면 | 탐지만으로는 가치가 없다. 밖으로 나가는 순간에 쓴다 |
| 켜는 단위 | **테넌트 설정(기본 꺼짐)**. 서버 스위치는 없다 | 켜면 모든 파일을 Tika로 추출하는 비용이 생긴다. 관리자가 켜고 기존 파일 검사를 누르는 방식 |
| 문서 AI와의 관계 | 테넌트가 문서 AI를 꺼도 민감정보 탐지만 켤 수 있다. 이때 **추출만 하고 임베딩(외부 API)은 하지 않는다** | 문서 AI opt-in의 이유(본문이 외부 API로 나감)를 깨지 않는다 |

## 1. 전체 흐름

```
업로드·새 버전·덮어쓰기·복사·복원 → outbox CONTENT_CHANGED → stowbase.resource.content
  └ stowbase-docai-extract (기존) — 테넌트 조건: 문서 AI 켜짐 OR 민감정보 탐지 켜짐   ← 바뀜
       └ tb_document_chunk 저장 → outbox EXTRACTED → stowbase.document.extracted
            ├ stowbase-docai-index (기존) — 문서 AI 꺼진 테넌트면 건너뜀            ← 바뀜(가드 추가)
            └ stowbase-pii-scan (신규) — PG 청크 → 탐지기 → tb_pii_scan
                                       └ HIGH → (선택) 파일 주인 알림

공유 생성·변경(전체 공개 링크, 다른 테넌트 사용자 공유)
  └ 대상 파일(폴더면 하위 파일)에 HIGH가 있으면 → 테넌트 정책대로 경고(확인 필요) 또는 차단
```

### 1-1. 문서 AI 쪽 변경(작지만 보안상 중요)
- 지금 추출기는 `DocumentAiTenantPolicy.isEnabled`로 걸러지고, 색인기는 테넌트를 다시 보지 않는다(추출된 것만 오니까).
- 추출 조건을 `needsText` = 문서 AI 켜짐 **또는** 본문이 필요한 다른 기능(`TextDemand` 구현, 지금은 `PiiTenantPolicy`)이 켜짐으로 넓힌다. OCR·자동 분류도 같은 자리에 붙는다.
- 그래서 **색인기에도 테넌트 가드를 넣는다.** 그래야 문서 AI를 끈 테넌트의 본문이 임베딩 API로 나가지 않는다. 테스트로 고정한다(문서 AI 꺼짐 + 민감정보 켜짐 → 청크는 생기고, 색인하지 않는다).
- 요약·Q&A·검색은 지금처럼 문서 AI 설정만 본다.

## 2. 탐지 규칙

### 2-1. 유형

| 유형 | 등급 | 형식 | 검증(오탐 줄이기) |
|---|---|---|---|
| `RRN` 주민등록번호 | HIGH | `YYMMDD-[1-4]NNNNNN` | 생년월일이 실제 날짜. 체크섬이 맞으면 확정(붙여 쓴 값이 국내 바코드 880·EAN-13이기도 하면 문맥어 필요). 2020-10 이후 번호는 뒷자리가 임의라 체크섬이 안 맞으므로, 그때는 하이픈이 있고 주변에 문맥어(주민, 생년월일 등)가 있을 때만 |
| `FRN` 외국인등록번호 | HIGH | 같은 형식, 성별 자리 `[5-8]` | 위와 같음 |
| `CARD` 카드번호 | HIGH | 13~19자리(공백·하이픈 4자리 묶음 허용) | Luhn + 알려진 앞자리(4, 51-55, 2221-2720, 34/37, 35, 9 국내 등). 붙여 쓴 값은 문맥어 필요 |
| `PASSPORT` 여권번호 | HIGH | `[MSRGD]\d{8}`, 차세대 `[MSRGD]\d{3}[A-Z]\d{4}` | 주변 문맥어(여권, passport) 필수 |
| `DRIVER` 운전면허번호 | HIGH | `NN-NN-NNNNNN-NN` | 앞 두 자리 지역코드(11~28) + 문맥어(면허, 운전 등) 필수 — 같은 모양 문서번호의 20%가 지역코드를 맞춘다 |
| `ACCOUNT` 계좌번호 | HIGH | 10~14자리, 하이픈 묶음 | 주변 문맥어(계좌, 입금, 은행 등) 필수. '국민·우리·하나·기업' 같은 은행 약칭은 값 바로 앞일 때만. 전화 모양·날짜로 시작하는 숫자 제외 |
| `PHONE` 휴대전화 | LOW | `01[016789]-NNNN-NNNN` | - |
| `EMAIL` 이메일 | LOW | RFC 단순형 | - |

- 문맥어는 매치 앞뒤 20자 안에서 찾는다. 유형마다 목록을 갖는다(한·영).
- **가장 가까운 이름표가 이긴다**: 값 앞에서 가장 가까운 문맥어가 다른 번호의 이름표(송장·주문·사업자·법인·거래번호·시리얼·ISBN·바코드·고객센터 등)면 버린다. 문맥어가 필요 없는 경우(묶음 카드번호, 체크섬 맞는 주민번호)에도.
- 건수는 **서로 다른 값**의 수다(하이픈·공백·대소문자·+82 표기를 맞춰서). 값은 세는 동안 메모리에만 있다.
- 규칙과 수치의 근거: [측정 문서](pii-detection-measurement.md).
- 탐지기 판(`detector_version`, 규칙 판 + 본문 형식 판 - 1)을 결과에 남긴다. 규칙을 고치면 판을 올리고, 백필로 다시 검사한다.

### 2-2. 파일 등급
- **HIGH**: HIGH 유형이 1건이라도 있음.
- **LOW**: HIGH는 없고, LOW 유형(서로 다른 값) 합계가 기준(기본 20건) 이상 — 연락처 명단 같은 파일. 명함·서명, 서명이 반복되는 메일 스레드로는 걸리지 않는다([측정 §2](pii-detection-measurement.md#2-파일-등급과-low-기준)).
- **NONE**: 그 밖. 공유 경고는 HIGH만 대상이다(LOW는 표시만).

### 2-3. 청크 겹침
- 청크는 앞뒤 100토큰씩 겹친다. 그래서 같은 값이 두 청크에서 잡힐 수 있다.
- 매치 위치를 문서 전체 기준(`char_start + 청크 안 위치`)으로 바꿔 중복을 없앤 뒤 센다.
- 청크 경계에 걸려 잘린 값은 겹침 덕분에 다른 청크에서 온전히 잡힌다.

### 2-4. 한계
- 추출 본문이 상한(`write-limit` 200만 자)에서 잘린 파일은 앞부분만 검사한다. 결과에 `truncated`를 남기고 화면에 "일부만 검사"로 보인다.
- 스캔 PDF·이미지는 OCR(docs/design/ocr.md)로 읽은 본문을 검사한다. 글자를 잘못 읽으면 놓칠 수 있고, 글자와 그림이 섞인 PDF 의 그림 속 글자는 검사하지 못한다. OCR 도입 전에 올린 파일은 민감정보 백필을 한 번 돌려야 검사되고, 읽히기 전까지는 미검사라 공유를 막지 않는다.
- 암호 걸린 문서, 지원하지 않는 형식, 50MB 넘는 파일은 문서 AI와 같이 검사 대상이 아니다.

## 3. 저장 — `tb_pii_scan` (V14)

악성코드 검사(`tb_malware_scan`)와 같이 **내용(스토리지 key) 단위**로 둔다. 소유자가 바뀌는 이동에도 결과가 그대로 따라가고(key가 같다), 새 내용은 새 행이다. 목록·공유 검사는 `tb_resource.resource_save_name = content_key`로 붙인다.

| 컬럼 | 설명 |
|---|---|
| content_key PK | 검사한 내용(`resource_save_name`) |
| user_seq, resource_seq | 검사를 부른 파일(관리 화면용) |
| level | `NONE` / `LOW` / `HIGH` |
| counts | jsonb, 유형별 건수(`{"RRN": 3, "PHONE": 12}`). **값은 없다** |
| first_page | 처음 찾은 쪽(HIGH 유형 우선, 모르면 NULL) — 사용자가 열어 확인할 위치 |
| truncated | 본문이 잘려 일부만 검사 |
| detector_version | 탐지기 판(`PiiDetector.VERSION`) |
| scanned_date | |

- 인덱스: 찾은 것만 최근 순 `(scanned_date desc) where level <> 'NONE'`, `(user_seq, resource_seq)`.
- 행이 없는 key = 검사 전(탐지를 켜기 전 파일, 처리 중, 추출하지 못한 파일).
- 영구 삭제된 파일의 행은 남는다(key가 다시 쓰이지 않아 보이지 않는다). 정리는 악성코드 결과와 함께 나중에.
- 문서 AI를 끈 테넌트의 파일은 `tb_document_index.status`가 EXTRACTED에서 멈춘다(색인하지 않음). 알림 규칙은 이 상태를 보지 않는다.

## 4. 공유 경고·차단

### 4-1. 대상이 되는 공유
- `PUBLIC_LINK`(링크를 가진 누구나, 익명 포함).
- `SPECIFIC_USERS` 중 **다른 테넌트 사용자**가 들어 있는 경우.
- 회사 안으로의 공유(`ORG_LINK`, 같은 테넌트 사용자)는 대상이 아니다. 업무상 일상적이라 매번 확인 창을 띄우면 경고가 무시되는 습관만 남는다.

### 4-2. 테넌트 정책 `pii_share_policy`

| 값 | 동작 |
|---|---|
| `OFF` | 표시만 한다 |
| `WARN`(기본) | 요청에 `piiAcknowledged=true`가 없으면 409 `PII_001`(건수 포함). 화면이 확인 창을 띄우고 다시 보낸다. 확인하고 공유하면 감사 로그 `SHARE_PII_ACKNOWLEDGED` |
| `BLOCK` | 403 `PII_002`. 감사 로그 `SHARE_PII_BLOCKED` |

- 폴더 공유는 하위 파일 중 HIGH가 있는지 한 번의 쿼리로 본다(`full_path_seq` 접두 + `level='HIGH'` 인덱스).
- 검사 전 파일은 막지 않는다. 탐지는 최선 노력이고, 업무를 막는 근거는 확인된 결과뿐이다.
- 이미 만들어진 공유에 나중에 HIGH가 생기면? 1차는 알림만(파일 주인). 공유를 자동으로 끊지 않는다.

### 4-3. 구현(Phase 2)
- **어디서 묻나**: `ShareExposureGuard.check`(drive 의 인터페이스, 구현은 `PiiShareGuard`)를 공유 쓰기 세 경로(등록 `POST /shares`, 수정 `PATCH /shares/{seq}`, 대상 교체 `PUT /shares/{seq}/targets`)에서 검증 직후·저장 전에 부른다. 검증을 통과한 대상 사용자 목록을 그대로 쓴다.
- **새 노출만 묻는다**(`PiiShareScope.of`): 전체 공개로 *바뀔* 때, 또는 지금 대상에 없던 다른 테넌트 사용자를 *넣을* 때. 이미 전체 공개인 공유의 권한만 바꾸거나 이미 공유받은 외부 사용자를 그대로 두는 수정은 묻지 않는다.
- **순서**: 주인 테넌트 → 탐지가 꺼졌으면 끝 → 노출이 없으면 끝 → 정책 OFF면 끝 → 그다음에야 HIGH 조회. 회사 안 공유는 쿼리를 하나도 더 하지 않는다(주인 테넌트 조회 제외). 설정은 `PiiTenantPolicy`가 30초 캐시한다.
- **조회**(`PiiExposureRepository`): 공유 트리와 같은 재귀(`ShareTreeJooq`)로 휴지통 밖 하위 파일을 훑고 `resource_save_name = content_key`, `level = 'HIGH'`로 잇는다. 파일이면 재귀가 자신 한 행에서 끝난다. 최대 1,000개에서 멈춘다.
- **응답**: `ApiRuntimeException.details` → 응답 `errors`로 요약 `{scope, highFiles, counts, files(최대 5)}`. 번호 값은 없다(저장한 적도 없다). `context`는 계속 로그에만 남는다.
- **감사 로그**: `SHARE_PII_ACKNOWLEDGED`는 `AuditLogContextHolder`에 쌓아 공유가 커밋될 때 함께 나가고(저장이 실패하면 남지 않는다), `SHARE_PII_BLOCKED`는 거절이라 `ImmediateAuditLogRecorder`로 바로(결과 FAILURE). 둘 다 분류 SHARE, 모양 SHARE_CREATE(링크 레벨 row), 테넌트는 정책을 정한 주인 테넌트. afterValue는 `{scope, highFiles, counts}` — `shareType` 키를 쓰지 않아 감사 전송이 공유 범위로 읽지 않는다.
- **MCP**: 확인할 사람이 없으므로 `piiAcknowledged`를 보내지 않는다. WARN 테넌트에서도 고위험 파일의 외부 공유는 MCP로는 되지 않고 `PII_001` 메시지가 돌아간다(웹에서 확인하고 공유).
- **화면**: 공유 다이얼로그가 `PII_001`을 받으면 요약으로 확인 창을 띄우고, 확인하면 같은 요청을 `pa=true`로 다시 보낸다. `PII_002`는 안내만 하고 다이얼로그를 닫지 않는다(설정을 바꿔 다시 저장할 수 있게).
- 정책을 바꾸는 관리자 API·화면은 Phase 3에서 붙였다(§5-1). 기존 공유에 나중에 HIGH가 생겼을 때의 알림은 §4-4.

### 4-4. 이미 열린 공유 아래에 HIGH가 생기면 알림(Phase 3)
- **왜**: 공유할 때의 경고·차단은 그 순간의 내용만 본다. 회사 밖으로 공유해 둔 폴더에 나중에 올라온 파일, 내용이 바뀐 파일은 아무도 모른다.
- **언제**: `PiiScanService`가 지금 내용의 결과를 HIGH로 저장했고, 같은 내용(content_key)의 이전 결과가 없었거나 HIGH가 아니었을 때. 탐지기 판을 올려 다시 검사해도 이미 HIGH였으면 다시 알리지 않는다.
- **노출 판정**(`PiiExposureRepository.findExposure`): 파일 자신과 휴지통 밖 조상 폴더의 만료 전 공유 중 전체 공개 링크, 또는 다른 테넌트 사용자가 대상인 것. 조상 공유의 대상은 하위에 모두 닿으므로(공유 권한과 같은 규칙) 하나라도 있으면 노출이다.
- **받는 사람**: 파일 주인. 알림 `PII_EXPOSED`(파일 이름만 — 번호 값은 없다). 공유 정책이 OFF인 테넌트에는 보내지 않는다.
- **부수 효과**: 결과 저장 뒤라 실패를 삼킨다(악성코드 알림과 같다). 공유를 자동으로 끊지 않는다(§8).
- **한계**: HIGH 파일을 외부 공유 폴더로 *옮기거나 복사*하는 경우는 내용이 같아 다시 검사하지 않으므로 알리지 않는다(이동·복사 경로의 공유 경고는 별건).

## 5. 화면
- 목록 이름 옆 '민감정보' 표시(HIGH), 상세 패널에 유형별 건수·처음 찾은 쪽·"일부만 검사".
- 공유 다이얼로그: `PII_001`이면 "주민등록번호 3건, 카드번호 1건이 들어 있습니다. 그래도 공유할까요?"
- 관리자 '보안 > 민감정보 탐지': 켜기·정책(OFF/WARN/BLOCK)·LOW 기준, 등급별 파일 수, HIGH 파일 목록(커서), 기존 파일 검사(백필).

### 5-1. 구현(Phase 3)
- **관리자 API** `/api/v1/admins/pii`(요청자 테넌트 범위): `GET` 현황(서버 가능 여부·켜짐·정책·LOW 기준·등급별 수, 미검사 포함), `PUT /settings`(켜기·정책을 함께 저장 → `PiiTenantPolicy.evict` → 바뀐 값만 설정 감사 로그 `piiScan`·`piiSharePolicy`), `GET /high-files`(커서: 검사 시각·파일), `POST /backfill`.
- **현황은 '지금 내용' 기준**: 휴지통 밖 파일의 `resource_save_name`으로 `tb_pii_scan`을 잇는다. 내용이 바뀌어 새 검사가 아직 없으면 미검사로 센다.
- **백필**(`PiiBackfillService`): 미검사이거나 탐지기 판이 낮은 파일에 `CONTENT_CHANGED`를 아웃박스로 1,000개씩 넣는다(비동기). 지금 내용의 추출이 이미 진행 중인 파일은 건너뛴다. 지원하지 않는 형식처럼 다시 해도 본문이 생기지 않는 파일은 빼되, OCR 이면 읽을 수도 있는 이미지·스캔 PDF(OCR 도입 전에 올렸거나 읽다가 죽은 것)는 넣는다. 추출된 청크가 있으면 추출기는 다시 뽑지 않고 추출 완료 이벤트만 다시 낸다(옛 방식으로 추출한 PDF 는 다시 뽑고 다시 검사한다). 서버가 문서 AI를 끄면 `PII_003`, 테넌트가 끄면 `PII_004`.
- **목록·상세**: `PiiStatusLookup`이 서버·테넌트 모두 켜졌을 때만 지금 내용의 등급을 한 번에 조회한다(꺼졌으면 쿼리 없음). 목록은 `piiLevel`(NONE은 비움)로 HIGH에만 배지, 상세는 `pii{level, counts, firstPage, truncated}`. 목록 표시는 `ResourceUseCase`가 내는 목록(내 드라이브·공유·검색 등)에 한한다.
- **LOW 기준**은 서버 설정(`stowbase.pii.low-threshold`)이라 화면에서는 보여 주기만 한다.
- 관리자 설정 화면의 공통 조각(카드·켜기/끄기·선택)은 악성코드 화면과 함께 `admin/common/SettingControls`로 뺐다.

## 6. 포트와 패키지

```
pii/
  detect/   PiiDetector(포트), RegexPiiDetector, PiiPattern(유형별 구현), PiiMatch, PiiReport
  scan/     PiiScanService(청크 읽기 → 탐지 → 저장, 멱등), PiiEventListener
  policy/   PiiTenantPolicy(켜짐·정책 캐시), PiiShareGuard(공유 검사)
  query/    관리자·목록용 조회
  backfill/ PiiBackfillService
```
- 유형 추가 = `PiiPattern` 구현 하나 + 테스트. 탐지기는 Spring이 모든 구현을 주입받는다.

## 7. 구현 단계

### Phase 1 — 탐지 파이프라인
- [x] V14 `tb_pii_scan`, 테넌트 설정 `pii_scan_status`(기본 꺼짐)
- [x] 문서 AI 변경: 추출 조건(문서 AI OR `TextDemand`), 색인기 테넌트 가드. 가드를 빼면 통합 테스트가 실패하는 것(INDEXED가 됨)까지 확인
- [x] 탐지기 8개 유형 + 문맥어 + 청크 겹침 중복 제거. 유형별 양성·음성 단위 테스트(주문번호·ISBN·사업자번호·날짜·일반 전화가 잡히지 않는지)
- [x] 컨슈머 `stowbase-pii-scan`(재시도는 문서 AI 토픽 설정, DLQ는 `stowbase.pii.scan.dlq`로 따로), 멱등(같은 content_key·같은 판이면 건너뜀)
- [x] 지표: `stowbase.pii.scan{level}`(건수·시간), `stowbase.pii.found{type}`
- [x] 통합 테스트: 문서 AI 꺼진 테넌트 + 탐지 켬 → 추출 → `tb_pii_scan` HIGH(RRN·PHONE·ACCOUNT 각 1)·NONE, 상태 EXTRACTED, OpenSearch 문서 0

### Phase 2 — 공유 경고·차단
- [x] `pii_share_policy`, `PiiShareGuard`를 공유 생성·변경(전체 공개 링크·다른 테넌트 사용자) 경로에
- [x] `PII_001`(409)/`PII_002`(403), 감사 로그 2종(+ `AuditEventType`, 화면 라벨)
- [x] 화면: 공유 다이얼로그 확인 창·차단 안내(ko/en/es)
- [x] 테스트: 노출 판정(단위), 가드 정책별 동작(단위), 폴더 하위·휴지통·옛 내용 조회(PostgreSQL), 응답 `errors`(MVC)

### Phase 3 — 화면·운영
- [x] 목록·상세 표시, 관리자 화면(탐지 켜기·공유 정책·현황·HIGH 목록·백필). 테스트: 현황·HIGH 목록·미검사 조회(PostgreSQL), 관리자 유스케이스(단위)
- [x] 기존 공유에 나중에 HIGH가 생기면 파일 주인에게 알림(§4-4, 알림 `PII_EXPOSED`). 테스트: 노출 판정(조상·만료·회사 안·휴지통, PostgreSQL), 새로 HIGH일 때만(단위)
- [x] 측정: 합성 말뭉치(유효 체크섬 번호·Luhn 카드 + 함정 숫자)로 유형별 재현율·함정 오탐, 처리 속도(MB/s), 백필 시간(추정). 결과로 규칙을 고쳐 탐지기 판 2(부정 문맥어, 은행 약칭, 전화·날짜·바코드 제외, 운전면허 문맥어, 서로 다른 값으로 세기). LOW 기준 20 유지. 회귀 테스트 `PiiCorpusRegressionTest` — [측정 문서](pii-detection-measurement.md)

## 8. 경계(이번에 하지 않음)
- 찾은 값 마스킹·자동 가림(문서 편집)
- 이름·주소 같은 자유 형식 개인정보(NER·LLM 필요)
- 이미 만들어진 공유의 자동 해제
- 글자와 그림이 섞인 PDF 의 그림 속 글자(docs/design/ocr.md)
