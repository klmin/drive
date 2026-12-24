# 다음 세션 시작점 (인계)

> 작성: 2026-11-20 저녁(같은 날 오전 판을 갱신), 2026-11-22 §2-0·§3 갱신(로컬 청크 이어 올리기 API·브라우저 확인, 라이선스 검사 스위치), 2026-11-23 테스트 정리(#84·#85)·테스트 S3(RustFS)·Actions 사용량 반영, 2026-12-11 `handoff-2026-12-10.md` 를 합침(§2-B, §3-0, §5-1), 2026-12-15 #139~#164(문서 AI·악성코드·민감정보·AI 어시스턴트·하네스) 반영(§2-A, §3-0). 긴 세션을 끊고 새 컨텍스트에서 이어가기 위한 문서. 새 세션은 **이 파일부터** 읽는다.
> 다 읽고 이어갔으면 이 파일의 §2 "진행 상태"·§3 "다음 할 일"만 고쳐 두고, 오래되면 지운다(내용은 아래 링크 문서에 다 있음).

## 1. 읽는 순서
1. 이 파일의 **§3 다음 할 일**: 무엇부터 할지 정해 두었다(§3-0 이 지금 열린 것)
   - 하네스 작업이면 [harness.md](harness.md), TS 전환이면 [../design/typescript-migration.md](../design/typescript-migration.md) 부터
   - 기능별 설계·현재 동작은 `docs/design/` 의 해당 문서(§2-A 표)
2. [upload-session.md](upload-session.md): **남은 작업 전체**(A 단계 4 / B 운영 전 / C 정리), 항목마다 왜·어디·완료 기준
3. [../design/upload-session-as-built.md](../design/upload-session-as-built.md): **지금 코드가 실제로 어떻게 동작하는지**(흐름·잠금 순서·정리·설정·코드 위치·테스트)
4. [../design/upload-session-redesign.md](../design/upload-session-redesign.md): 확정 설계·결정 이유(필요한 절만)
5. `AGENTS.md`: 리뷰 기준(한국어, P0~P2)

## 2. 진행 상태 (2026-12-15 기준)

### 2-A. 최근 — 2026-12-11~15 (PR #139~#164 머지, main `6c482d1`)

| 영역 | PR | 내용 | 문서 |
|---|---|---|---|
| 업로드 | #139~#141 | 백업 브랜치·화면 이동 재개 E2E 기록, 세션을 열 때 대상(부모 폴더·대상 파일)이 살아 있는지 확인(없으면 404 `RESOURCE_005`) | [upload-session.md](upload-session.md) |
| 문서 AI | #142~#147, #161 | Phase 1~5: outbox·Kafka 파이프라인(추출·색인), 요약 API·탭, 드라이브에 묻기(하이브리드 검색·권한 필터·근거 답변, 근거 품질 가드), 전체 검색 본문 매치, 유사 문서. OpenAI gpt-5.x 호환(`max_completion_tokens`·추론 강도) | [document-ai.md](../design/document-ai.md), [측정](../design/document-ai-measurement.md) |
| 악성코드 검사 | #148~#150 | ClamAV 비동기 검사·결과 저장, 감염 파일 차단(모든 내보내기 경로)·테넌트 정책·알림·감사, 상태 표시·관리자 화면·런북 | [malware-scan.md](../design/malware-scan.md), [측정](../design/malware-scan-measurement.md) |
| 민감정보 탐지 | #151~#155 | 추출 본문에서 탐지(건수·등급만 저장), 외부 공유 경고·차단, 관리자 화면·백필, 측정·규칙 보정, 회사 밖 공유 아래 고위험 파일 알림 | [pii-detection.md](../design/pii-detection.md), [측정](../design/pii-detection-measurement.md) |
| AI 어시스턴트 | #156, #157, #159 | 범위를 정해 묻는 대화형 Q&A, 자연어 검색(라우터 LLM → `searchFiles`·`askDocuments`), 이어 묻기 | [ai-assistant.md](../design/ai-assistant.md), [자연어 검색](../design/ai-assistant-nl-search.md) |
| 하네스·품질 | #158, #160, #162, #163, #164 | Claude Code 권한·훅·스킬·알림과 Spotless, `docs/openapi` 최신 여부 검사(`OpenApiExportTest`), jOOQ 생성 코드 검증(`jooqVerify`)·main 마이그레이션 수정 금지 CI 검사·의존성 잠금(`gradle.lockfile`), `guard-bash.sh` 강화(판정 사례 198개), TS 전환 설계·하네스 할 일 문서 | [harness.md](harness.md), [TS 전환](../design/typescript-migration.md) |

- 문서 AI·어시스턴트는 테넌트 opt-in(본문이 외부 API 로 나감). OpenAI 키는 환경변수로만(커밋 금지).
- 프론트는 아직 plain JS(+ React 19, Next 15 정적 내보내기). TS 전환은 설계만 있고 0단계 전이다.

### 2-B. 2026-12-10~11 (PR #136·#137·#138 머지)

| PR | 내용 |
|---|---|
| #136 (머지 `d46fded`) | **Spring Boot 3.5.16 → 4.2.0**(Framework 7.1, Security 7.2, Hibernate 7.4, Flyway 12, jOOQ 3.21, Testcontainers 2), Jackson 2 → **3**, JDK 21 → **25**, Gradle 8.14.3 → 9.9.3. 업그레이드 직전 main 은 `b2f48b7`(백업 브랜치 `backup/boot-3.5.16`) |
| #136·#137 | **청크 업로드 일시정지 / 재개(빠진 파트만) / 취소**와 단계 표시(준비 중·전송 n%·마무리 중·취소하는 중). complete 중 취소는 V11 `cancel_requested_at` — 커밋 전이면 롤백해 FAILED(CANCELED)·410 `UPLOAD_011`, 이미 커밋됐으면 COMPLETED 그대로 늦은 취소 안내. 재개·다시 올리기·취소는 **업로드를 시작한 화면**(ss·url·query)을 대상으로 한다(`13189d3`) |
| #137 `d9d07aa` | **로그인 커넥션 풀 교착**: 트랜잭션을 연 채 시도 수 세기(REQUIRES_NEW)를 불러 요청 하나가 연결 2개를 잡았다(풀 50 에 동시 80건 중 28건 30초 뒤 500, 11-27 `cbfc545` 부터). 비밀번호 확인까지는 트랜잭션 밖, 확인 뒤만 `TransactionOperations` |
| #137 `53bf3eb` | 설치 이미지(`StowbaseInstaller/compose/stowbase/template/stowbase/Dockerfile`) Rocky 8.9 + JDK 21 → **Rocky 9.9 + `java-25-openjdk-devel`**(Rocky 8 저장소에는 21 까지) |
| #137 `d9a42cb` | 동시 다운로드 전후 재측정(k6 README 결과 7): 수정 전 실패(S3 풀 대기 초과) 100명 18·150명 314·200명 767 → 수정 후 0, 넘치는 요청은 즉시 503 |
| #138 | **로그인 실패는 틀렸을 때만 센다**(같은 계정 정상 동시 로그인이 `AUTH_008` 로 잠기던 문제, `scaling-strategy.md` §3-5). 잠금 판단은 요청 시작 때 읽은 값, 실패만 조건부 UPDATE 로 원자적으로. 동시 틀린 시도의 추가 비교는 계정당 요청 수 제한(분당 10회)이 상한 — `LoginLockConcurrencyTest` |
| #138 | **다운로드 자리 먼저 잡기**(`DownloadStreamSlots`, 자리 = 스트림 상한 100): 단일 파일·버전·프로필 이미지가 S3 GetObject 를 열기 전에 자리를 잡고, 없으면 S3 를 부르지 않고 503. 측정(결과 7 "자리 먼저 잡기 전후"): 200명에서 S3 사용 중 연결 최대 188 → 100, GetObject 수 = 성공 수. Tomcat 바쁜 스레드는 줄지 않음(재시도 간격 없는 k6 가 즉시 거절을 더 자주 두드림) |
| #138 | 정상 업로드 전후 같은 조건 재측정(결과 8): 전후 실패 0, 동시 본문 최대 27 로 상한 50 에 닿지 않아 거절 0. deprecation 경고 0건(RestTemplate 은 Security 7.2 가 `RestOperations` 만 받아 `RestClientFactory#guardedRestOperations` 에서만 사유와 함께 끔). complete 중 취소로 등록된 DELETE 를 삭제 워커가 처리하는 것까지 테스트(`UploadChunkIntegrationTest#cancelWhileCompleting`) |

- Jackson: 앱 코드는 Jackson 3(`tools.jackson`)만 쓴다. Jackson 2 는 jjwt·governance-sdk·log4j2 YAML 때문에 런타임에만 남는다. 기존 DB 에 Jackson 2 로 저장된 OAuth2 인가 행을 읽는 것은 `OAuth2AuthorizationJackson2CompatibilityTest` 로 확인(배포 뒤에도 MCP 토큰 유지).
- 설정 키: `server.forward-headers-strategy` → `server.request.header.forwarded.strategy: web-server`.
- JDK 25 에서 2 vCPU CI 러너의 공용 풀 병렬도가 1 이면 `CompletableFuture` 가 작업마다 스레드를 만들지 않는다 → 동시성 테스트는 작업마다 스레드를 만드는 executor 를 쓴다(`ed59ca8`).
- 백엔드 전체 테스트 2,952개 통과(187 skipped 는 기존과 같음, #138 시점).

**화면 이동 재개·취소 브라우저 E2E (2026-12-11, main `913d641`)** — 로컬 compose + jar(8080) + Next dev(3000), Playwright(Chromium, 업로드 8MB/s 제한), 200MB(파트 13개). tester 가 owner 의 공유 폴더(`/shared/?pfs=1&ss=5`, 업로드 권한)에서 올리다 멈추고 사이드바 **내 드라이브**(`/drive/`)로 옮긴 뒤 누른다. 같은 시나리오를 수정 전(`13189d3^`) 프런트로도 돌려 비교했다.

| 시나리오 | 수정 후 | 수정 전 |
|---|---|---|
| 파트 4개 올린 뒤 일시정지 → 이동 → 재개 | 같은 세션(owner·폴더 1)에 **5~13만** 보내고 COMPLETED, 파일은 owner 폴더 1 | `ss` 없이 새 세션(tester·폴더 1)을 만들어 1~4부터 다시 → `TARGET_DELETED` 로 실패, 화면은 멈춤. 원래 세션은 PENDING 으로 남음 |
| 일시정지 → 이동 → 취소 | 원래 세션에 `DELETE` → FAILED(`CANCELED`), 파일 없음 | (수정 전에도 세션 id 로 지워 같음 — 비교 생략) |
| 전송 중 취소 → 이동 → 다시 올리기 | `sharedByUserSeq:5`·`parentFolderSeq:1` 로 새 세션 → COMPLETED, 파일은 owner 폴더 1 | `ss` 없이 tester 세션 → `TARGET_DELETED` 실패 |

- 서버는 `ss` 없이 남의 폴더(`parentFolderSeq`)를 받아도 청크 세션을 만들고(멀티파트·용량 예약까지), 첫 파트 PUT 의 `isTargetAlive` 에서야 `TARGET_DELETED` 로 끝냈다 → 같은 날 세션을 열 때 거르도록 고침(§3-0).
- 일시정지·재개·취소 자체의 브라우저 E2E(2026-12-10, PR #136): 준비 중 취소, 전송 중 일시정지 → 재개(빠진 파트만), 전송 중 취소, 마무리 중 취소(파일 없음·DELETE 등록), 늦은 취소(COMPLETED 유지·안내), 덮어쓰기 취소 → 다시 시작(같은 파일의 새 버전), 32MB 미만(단계 표시 없이 단일 요청), 영어 문구 폭. 일시정지·취소·실패 때 진행률을 서버에 확정된 양으로 되돌리는 보정도 이때 넣었다(끊긴 파트 바이트가 남아 46% 로 보이던 것, 실제 31%).

**아래 2-0 ~ 2-3 은 2026-11-20 ~ 11-23 기록(모두 main 에 머지).**
업로드 세션 재설계는 **단계 0~4, B 의 보안 항목, 지표·알림, 운영 버킷 lifecycle 점검까지 끝났다.** 기능은 다 만들었고 관련 테스트는 PR CI 에서 통과한다.
**배포 전 필수로 남은 것은 없다**(2026-11-22 판단, §3). 첫 설치처 배포 때 확인할 것(운영형 스토리지 조립 시간, 청크 업로드를 여는 환경의 앞단 설정)과 선택적인 정리·개선만 남았다. 단, 부하 쪽은 #77 수정 후 재측정과 업로드 파트 동시 상한이 남아 있다(§3-3, 2026-11-23 k6 README 에서 옮겨 적음).

### 2-0. 2026-11-22 로컬 청크 이어 올리기 확인 (코드 변경 없음)
로컬 compose(PostgreSQL + **RustFS 1.0.0**, Windows 11·Docker 29) + 로컬 백엔드(main `9bf92e7`)에 **청크 API 를 스크립트로 직접 호출**해 확인했다(브라우저 아님). 파트 16MB, 동시 4개. 파일 내용은 파트마다 다른 텍스트.

| 확인 | 결과 |
|---|---|
| 1GB: 파트 일부(26/64, 중간중간 빠짐)만 보낸 뒤 `GET /uploads/{id}` → 빠진 38개만 → complete | 올라간 파트 목록이 보낸 것과 정확히 같음. 전송 2.9s + 4.3s, **complete(조립+크기 확인+매직바이트+커밋) 0.38s**. DB 크기·사용량·저장소 객체 SHA-256 원본과 일치 |
| 파트 PUT 도중 연결 끊김(Content-Length 선언 후 절반만 보내고 소켓 종료) | 세션 PENDING 유지, 끊긴 파트는 목록에 없음 → 그 파트만 다시 보내고 complete 성공 |
| 동시 complete 2번(중복 클릭) | 하나 200, 하나 409. 파일 1개. 끝난 뒤 complete 재요청은 같은 결과 200(멱등) |
| 1GB 절반 전송 뒤 **백엔드 강제 종료(taskkill /F) → 재기동** → 다시 로그인 → 이어 올리기 | 세션 PENDING·올라간 32개 유지, 빠진 32개만 보내고 complete 0.32s 성공, 크기·사용량 일치 |
| 3GB(파트 188개) | 전송 14.9s, **complete 0.24s** |
| 공통 | 끝난 뒤 미완성 멀티파트·진행 중 세션 남지 않음 |

- 판단: 로컬 RustFS 에서는 조립이 1초 미만이라 COMPLETING 30분·세션 TTL 1시간과 차이가 크다. 다만 로컬 디스크 숫자라 Ceph·AWS 에서는 더 걸릴 수 있어 숫자 변경 근거로는 쓰지 않는다(§3-1).
- **브라우저(웹 화면) 1GB 이어 올리기**도 확인했다. 업로드 다이얼로그로 1GB 를 올리다 파트 8개 시점에 새로고침 → `localStorage`(`stowbase.chunkUploads`)에 세션이 남고 서버 세션 PENDING → 같은 파일(이름·크기·수정 시각 동일)을 다시 고르면 **새 세션 없이** `GET /uploads/{id}` → 빠진 파트(11~64)만 PUT → complete. 저장소 객체 SHA-256·사용량 일치, 진행 중 세션 0. (파일은 OS 선택 창 대신 페이지 안에서 만든 `File` 을 파일 입력에 넣었다. 로컬은 전송이 빨라 600MB 는 새로고침 전에 끝나므로 "파트 N개 완료 시 새로고침"을 스크립트로 걸었다.)
- 라이선스 검사는 기본 꺼짐이라 로컬에 라이선스 파일이 없어도 웹 로그인이 된다(`STOWBASE_LICENSE_ENFORCEMENT_ENABLED`, `StowbaseAPI/ENV_VARIABLES.md`).
- 로컬에서 재현할 때: 테넌트 총 용량(10GB)이 테스트 사용자 할당량으로 차면 사용자 생성이 `QUOTA_007` 이다. 로컬 DB 에서 테스트 사용자 `total_quota_byte` 를 사용량만큼으로 줄이고 다시 한다.

### 2-1. 2026-11-20 이 세션에서 한 것

| PR | 내용 |
|---|---|
| #64 | **다운로드 멈춤 수정**: 스트림 전용 풀 `StowbaseStream-`(대기열 없음, 포화 시 503), `spring.mvc.async.request-timeout` 해제, 커밋 후 실패 시 연결 끊기(`CommittedResponseExceptionResolver`). 리뷰 반영: 거절 시 이미 연 S3 응답을 `abort()` 후 닫기(`PendingDownloadStreams`), 503 전에 다운로드 헤더(Content-Length 등) 제거, 로그 값 `LogSafe`(CodeQL 2건) |
| #66 | 문서: 지표·알림 항목을 실제 구현과 맞춤, #59·#64·#65 반영 |
| #67 | **업로드 중 대상 삭제 조기 실패**: 파트 PUT 때 대상(신규는 부모 폴더, 버전·덮어쓰기는 대상 파일)이 휴지통·삭제면 FAILED(`TARGET_DELETED`) + ABORT + 409 `UPLOAD_001` |
| #68 | **COMPLETING 시간 초과 알림**: 시간 초과 사유를 `COMMIT_ERROR` 에서 `COMPLETING_TIMEOUT` 으로 분리. 알림 `stowbase-upload-completing-timeout`(15분 안에 시간 초과 발생), `stowbase-upload-completing-stale`(45분 넘게 남음 = 정리 스케줄러 정지). PG 지표 `stowbase_upload_active_oldest_completing_seconds` |
| #69 | **운영 버킷 lifecycle 점검**: 운영자의 버킷 전체 abort 규칙이 같거나 짧으면 겹치는 규칙을 더하지 않음, 예전 형식(Prefix) 규칙은 Filter 로 바꿔 다시 씀, 객체 만료 규칙은 경고. 수동 설정 문서 `StowbaseInstaller/docs/storage-bucket-lifecycle.md` |

같은 날 다른 세션에서 머지된 것: #59(통합 테스트 test 프로필 고정 + 백엔드 테스트 CI `backend-test.yml`), #65(`StowbaseFixtures` 로 꺼 둔 16건 다시 켬).

2026-11-23 다른 세션에서 머지된 것(테스트만, 기능 코드 변경 없음):
- #84: 클래스 단위로 꺼져 있던 통합 테스트 40개 클래스를 다시 켬(클래스 `@Transactional`). 실행 테스트 2,332 → 2,490. 지금 테스트 DB 에서 실패하는 메서드는 `@Disabled("dev DB 고정 데이터 의존(<오류코드>) — ...")` 로 메서드 단위로 끔 — 약 148개, `StowbaseFixtures` 로 옮길 대상(AUTH_009·USER_005·REQUEST_006 가 대부분). `SsoControllerTest`(실제 IdP)·`CephTokenManagerTest`(실제 Ceph)는 외부 시스템이라 꺼 둠.
- #85: 테스트가 아닌 정리·유틸 메서드 5개(`clearTestApiKeys` 3, `generateRsaKey`, `logout`)와 `SsoControllerTest` 주석 속 RSA 개인키 삭제.

### 2-2. 그 전까지 한 것

| PR | 내용 |
|---|---|
| #9 | 단계 0~2: 세션 테이블(V6)·S3 멀티파트·삭제 워커 action 분리·세션 정리 스케줄러·버킷 lifecycle |
| #19 | 단계 3-1: 신규 저장(웹·MCP·복사·템플릿)을 세션 경로로 |
| #22 | 단계 3-2: 버전 저장·덮어쓰기·복원·웹오피스를 세션 경로로, 옛 핸들러·보상 롤백 제거 |
| #27 | 이름 결정 경로 잠금(부모 폴더/사용자 행) + 교착 3건 수정(사용자 행 항상 먼저) |
| #31·#36 | 문서: as-built·todo·인계 |
| #35 | CI: CodeQL 업로드 없이 분석만(private 저장소) |
| #38 | 단계 4 백엔드: 청크 업로드 API `/api/v1/uploads`(시작·파트 PUT·상태·complete·취소·목록) |
| #40 | `GET /users/quota` 에 `uploadingByte`(진행 중 합계, IS_FULL 안내용. 막대는 확정값만) |
| #43 | 덮어쓰기 세션은 사전 용량 검사에 증가분만(V7 `reserve_byte`) |
| #45 | 프론트 청크 업로더(직접 구현 `utils/chunkUpload.js`, 32MB 이상만 청크, 이어 올리기·취소·진행 중 목록) |
| #49 | 앞단 프록시 문서(본문 상한·타임아웃), 번들 Apache `ProxyTimeout 300` |
| #50·#56 | 업로드 세션·삭제 대기열 DB 지표(`stowbase_upload_active_*`, `stowbase_storage_deletion_*`)와 정리 알림 |
| #51 | 커밋 tx 권한 재확인(청크 complete 만, 실패 = `PERMISSION_DENIED`) |
| #53 | 매직바이트 검사(Tika, 실행 파일 차단, 415 `UPLOAD_010`) |
| #55 | Content-Type 은 서버가 확장자로 결정 |
| #57 | CodeQL 발견 32건 정리(`LogSafe` 로 로그 줄바꿈 제거 등) + `FAIL_ON_FINDINGS: 'true'` |
| #60 | 프론트 423 잠금·QUOTA_003 분기 수정(오류 응답에 `status` 가 없음), MCP 요청·응답 본문 로그는 DEBUG 에서만 |
| #63 | 옛 흐름 호환 코드 제거(`cleanVersionIfExists`·저장 마커·PENDING 만료 판정·`VERSION_PROCESSING`·버전 롤백 쿼리) |

**업로드 경로 정리**
- 웹 화면의 신규·덮어쓰기·새 버전은 모두 `UploadDialog` 한 곳에서 처리한다. 32MB 이상은 청크 API, 미만은 기존 단일 요청(`POST /files`)이다.
- 두 방식 모두 서버에서는 같은 세션 흐름(`UploadSessionWriter`)을 거친다. 그래서 커밋 시 용량 확정·매직바이트·Content-Type·실패 정리가 똑같이 적용된다.
- 웹오피스 저장·MCP·API Key 업로드·복사·복원은 청크 대상이 아니다(서버 내부 처리, 또는 청크 API 를 외부에 공개하지 않음).

### 2-3. 만들었지만 실제 환경에서 확인하지 못한 것
2026-11-20 작업 PC 에 Docker·Grafana·PostgreSQL·실제 버킷이 없어서, 단위 테스트와 PR CI 까지만 확인했다.
- ~~**#68 알림 규칙·PG 쿼리**~~ → 2026-11-22 로컬 관측 스택(Grafana 12.1.1·Alloy v1.10.1·Prometheus v3.5.0)에서 확인. `stowbase-rules.yaml` 14개 규칙 모두 로드·평가 오류 없음, 업로드 두 규칙(완료 처리 시간 초과·정리 안 됨)은 inactive(멈춘 세션 없음). `stowbase_upload_active_oldest_completing_seconds{status=PENDING|COMPLETING}`·`stowbase_upload_session_ended_total{reason="completing_timeout"}` 수집됨. 실제로 울리는 것까지는 안 봄(오래된 COMPLETING 세션을 만들어야 함).
  - 관측 스택은 기동 때만 규칙·Alloy 설정을 읽는다 — 저장소를 갱신했으면 `docker compose up -d` 후 `docker compose restart grafana alloy`.
  - 로컬 `observability/.env` 의 `STOWBASE_METRICS_TARGETS` 가 부하 테스트 포트(8092)면 일반 로컬 앱(8091) 지표를 못 가져와 "Stowbase 메트릭 수집 끊김" 이 울린다. 확인할 때만 `STOWBASE_METRICS_TARGETS=host.docker.internal:8091 docker compose up -d alloy`.
  - 로컬 `.env` 가 `STOWBASE_SCHEDULER_BATCH_ENABLED=false` 면 삭제 대기열이 처리되지 않아 "스토리지 정리 밀림" 이 대기·발생한다(규칙은 정상).
- **#69 lifecycle 병합**: 실제 AWS S3·Ceph RGW 버킷에서 기존 규칙과 합쳐 PUT 되는지. 특히 예전 형식(Prefix) 규칙 변환.
- ~~**#64 다운로드 풀 포화**~~ → 2026-12-10·11 k6 동시 다운로드 측정(결과 7)에서 503·abort 확인.

## 3. 다음 할 일
**배포된 설치처는 아직 없다.** 위에서부터 한다.

0. **지금 열린 것**(2026-12-15)
   - 열린 PR 없음. 다음 후보(사용자가 고른다):
     - [ ] 하네스 [harness.md](harness.md) A1(steward 스킬) → A3(Codex 하네스 리뷰 기준) → A2(remind-openapi 훅) → A4(StowbaseFront 하위 지침). 항목마다 새 세션 명령이 있다
     - [ ] TS 전환 [../design/typescript-migration.md](../design/typescript-migration.md) 0단계(도구·typecheck·테스트 하네스). A1·A3 을 먼저 하면 리뷰 라운드가 준다
   - 아래는 2026-12-11 기준 항목(남은 것은 그대로 유효):
   - [x] PR #138 머지(`2376c6b`, 2026-12-11).
   - 리포 밖(사용자 PC·운영):
     - [x] 백업 — 브랜치 `backup/boot-3.5.16` → `b2f48b7`(2026-12-11). 클라우드 세션은 태그 push 가 막혀 태그 대신 브랜치로 남겼다. 지우거나 옮기지 않는다. 태그가 필요하면 로컬에서 `git tag backup/boot-3.5.16 b2f48b7 && git push origin refs/tags/backup/boot-3.5.16`
     - [ ] 운영 서버·설치처 런타임을 JDK 25 로. 컨테이너 OS 가 Rocky 8 → 9 로 바뀌므로 설치 스크립트·볼륨 권한도 한 번 돌려 본다.
     - [ ] IntelliJ 의 Gradle JVM·Project SDK 를 25 로.
   - [x] 다른 화면으로 옮긴 뒤 재개·취소·다시 올리기가 원래 대상으로 가는지 브라우저 E2E(2026-12-11, §2-B 표). 수정 전 프런트에서는 재개·다시 올리기가 실패하는 것도 확인.
   - [x] 업로드 세션을 열 때(`UploadSessionWriter.open`) 대상(부모 폴더·대상 파일)이 그 드라이브에 살아 있는지 본다 — 없는 폴더·`ss` 를 빠뜨린 남의 폴더는 세션·멀티파트 없이 404 `RESOURCE_005`(2026-12-11). 전에는 주인 요청이면 권한 확인이 리소스를 안 봐서 세션이 열리고 첫 파트에서 `TARGET_DELETED` 로 끝났다.
   - [ ] k6 를 WAS 와 다른 머신에서 돌려 업로드 비정상 클라이언트의 피해 사용자 지연을 다시 본다(결과 8, [scaling.md](scaling.md) D). 한 머신 측정은 docker 네트워크 경로가 막혀 앱 쪽 효과가 안 보였다.

1. **배포 시 확인 — 운영형 스토리지 조립 시간**(배포 전 필수 아님, 2026-11-22 결정)
   - 첫 Ceph·AWS 설치처 배포 때 1GB 하나를 청크로 올려 complete 시간을 본다. COMPLETING 이 30분(`stowbase.upload.completing-timeout`)을 넘기면 정리 스케줄러가 FAILED(`COMPLETING_TIMEOUT`) + 객체 삭제를 한다.
   - 필수에서 뺀 이유: 배포된 설치처가 없고, complete 는 올라간 파트를 서버측에서 잇는 작업이라 로컬 RustFS 1초 미만(§2-0) 대비 30분 제한 여유가 매우 크다. 넘기면 #68 알림(`stowbase-upload-completing-timeout`·`stowbase-upload-completing-stale`, 로드 확인됨 §2-3)이 잡는다.
   - 측정 결과로 정할 것: COMPLETING 30분과 세션 TTL 1시간을 그대로 둘지. 바꾸면 #68 알림 기준(45분)과 as-built 의 정리 표도 같이 고친다.
   - MinIO 는 공식 이미지(`minio/minio`·`quay.io/minio/minio`)를 더는 공개로 받을 수 없어(2026-11-22 확인, 테스트도 `fb06dd2` 에서 RustFS 로 교체) 측정 대상에서 뺀다. 남은 대상은 Ceph(사내망)·AWS S3.
2. **배포 시 확인 — 청크 업로드를 여는 환경의 앞단 설정**
   - Developers 저장소 `infra/kubernetes/helm/cloud-drive` 는 **AWS ALB**(`ingressClassName: alb`)라 요청 본문 상한이 없다 → 원래 걱정한 nginx 기본 1MB(413) 문제는 해당 없음. 타임아웃은 ALB idle timeout(차트 설정값)이고 16MB 파트 PUT 은 수 초라 문제 없음.
   - 그 환경의 Stowbase 프론트 nginx(`frontend.yaml`)는 `/api`·로그인 화면을 404 로 막은 플레이그라운드 구성이라 웹 화면 청크 업로드 경로가 열려 있지 않다. Stowbase API 가 그 환경에서 어느 경로로 나가는지는 확인 안 함 — 그곳에서 청크 업로드를 열 때 그 경로의 본문 상한·타임아웃만 본다.
   - nginx·ingress-nginx·번들 Apache 를 쓰는 설치처는 #49 문서(본문 상한 1GiB·응답 대기 300초)대로 맞춘다.
3. **부하 관련 남은 일**([../../observability/k6/README.md](../../observability/k6/README.md) 결과 7 "남은 일")
   - ~~#77 수정 후 재측정~~ → 다운로드 2026-12-10(결과 7), 업로드 비정상 클라이언트 2026-11-27·정상 업로드 2026-12-11(결과 8). ~~업로드 파트 동시 상한~~ → PR #96.
   - 다운로드 상한(100)을 설치처 회선·스토리지 사양으로 정한다 — 측정 머신은 내부 전송이라 회선 병목이 재현되지 않는다. 운영과 같은 구성(WAS·스토리지 분리)에서 1인당 속도를 본다.
   - 클라우드 컨테이너에서 재측정하는 방법은 §5-1.
4. 그 다음 후보(선택, [upload-session.md](upload-session.md) 에 항목별 설명)
   - B: 감사 로그 발행 시점(커밋 tx 안 + `AFTER_COMMIT`) 검토
   - B: Ceph·RustFS 계약 테스트 — 그 스토리지를 쓰는 설치처가 생길 때
   - A: 청크 API 외부 공개(API Key·MCP 로 큰 파일) — 필요해질 때
   - C: 교착 남은 조합 점검(관리자 사용자 삭제·테넌트 정리)
   - C(단계 5 선택): 관리자 용량 축소 시 진행 중 세션 중단, presigned 직접 업로드, 대용량 복원·복사 비동기

5. **사용자 판단이 필요한 것 — 코드 밖**(옛 로컬 메모 `HANDOFF-test-ci.md` 에서 옮김, 2026-11-23)
   - **키 교체(우선)**: 저장소가 2026-11-23 public 이었다. git 이력의 키는 노출된 것으로 보고 교체한다.
     - `application-test.yml` 의 AWS 키(`S3_ACCESS_KEY`/`S3_SECRET_KEY`, `AKIA…`) — 파일에서는 자리표시로 바꿨지만 이력에 남아 있다. IAM 에서 비활성화·삭제 후 새 키로.
     - 예전 사내 Ceph 키(#59 에서 파일에서 지움), SsoControllerTest 주석의 RSA 개인키·"슈퍼어드민 jwt 설정 key"(#85 에서 지움) — 모두 이력에 남아 있다.
     - 운영 로그에 이미 남은 민감정보 정리, OIDC client secret 교체(#47 이전 로그).
   - SaaS 에서 SSRF 가드 `STOWBASE_OUTBOUND_GUARD_ENABLED=true` 를 켤지(#44, 기본 꺼짐).
   - 개선 후보: JWT SSO 로그인이 요청마다 JWKS 를 가져온다 → 캐시.
   - 개선 후보: API 키가 `tb_api_key.api_key` 에 평문 저장·평문 일치 조회(DB 유출 시 키 노출) → 해시 저장 검토.
   - 테스트: "dev DB 고정 데이터 의존(<오류코드>)" 사유로 꺼진 메서드 약 148개를 `StowbaseFixtures` 로 옮기기(AUTH_009·USER_005·REQUEST_006 가 대부분). SsoControllerTest·CephTokenManagerTest 는 외부 시스템이라 꺼 둔다.
   - CI 가 안정되면 `dependabot.yml` 에 version updates 추가. Actions 시간 절약 후보: CodeQL 을 PR 마다가 아니라 main push·주간 실행으로만.

6. **분산 환경·대용량 트래픽**(2026-11-27 정리) — [scaling.md](scaling.md). A 의 주요 항목은 PR #96~#101 로 올라갔고(업로드 세마포어·IP 위조·로그인 잠금·API Key·IP 정책 캐시·테넌트 이름 캐시), A 의 남은 3개(Tomcat 타임아웃·MCP 로깅 필터·OIDC 캐시) 다음 B(Redis) 차례. 결정 이유는 [../design/scaling-strategy.md](../design/scaling-strategy.md). §3-3 의 "업로드 파트 동시 상한" 은 PR #96 으로 반영됐다.

**하지 않기로 한 것**
- 세션 TTL 1h·COMPLETING 30m 숫자 변경: 운영형 스토리지 측정(§3-1, 배포 시) 전에는 근거가 없다(로컬 RustFS 조립은 1초 미만, §2-0). 파트마다 `touch` 로 연장되고 동시 4개라, 16MB 파트 하나가 1시간을 넘기려면 초당 약 4.5KB 수준의 회선이어야 한다.
- 단일 요청·내부 쓰기의 커밋 tx 권한 재확인: 의도한 설계다. 요청 안에서 확인과 커밋이 바로 이어지고, 오래 걸리는 청크만 다시 확인한다.
- V6 인덱스 `CONCURRENTLY`: 배포된 곳이 없으니 그대로 둔다.

## 4. 바로 알아야 할 것
- **작업 폴더**: `C:\intelliJProject\klmin-drive` 는 다른 세션들도 같이 쓴다. 작업은 `git worktree add ../wt-<이름> -b <브랜치> origin/main` 으로 따로 만들고, 끝나면 `git worktree remove` 로 지운다.
- **Codex 리뷰**: PR 을 열거나 push 하면 자동이다(`codex-review-on-push.yml`). **`@codex review` 를 직접 달지 않는다**(중복이 생긴다). Codex 가 "We couldn't complete this review" 라고 했을 때만 직접 단다.
  - 끝났는지는 PR 의 `codex-review-state` 코멘트로 본다: `code_review.commit_sha` 가 최신 커밋이고 `"status":"completed"`, `has_any_findings:false` 면 통과.
  - push 할 때마다 새 커밋을 다시 리뷰하고, 새 지적을 낼 수 있다(#64 는 수정 커밋에서 abort 지적이 하나 더 나왔다). 지적은 직접 고친다(`@codex address that feedback` 은 환경 미설정이라 안 된다).
  - 문서에 "PR #N 완료"라고 쓰면, #N 이 아직 main 에 없을 때 Codex 가 지적한다(#66). 코드 PR 을 먼저 머지하고 문서 브랜치를 그 위로 올린다.
- **머지**: 사용자가 그 PR 에 대해 머지를 승인했을 때만 한다(PR 마다 따로 승인). "리뷰 통과하면 머지"로 승인받았으면 Codex 지적 0건 + CI 전부 성공일 때만 머지한다.
- **CI 체크**: `ci.yml` 의 `backend`(StowbaseAPI 변경 시 `./gradlew test bootJar`)·`frontend`(StowbaseFront 변경 시 lint·`node --test`·build)·`ci-passed`(둘을 묶은 결과 — main Ruleset 필수 체크, PR 필수·직접 push 불가), `Analyze (java-kotlin)`·`Analyze (javascript-typescript)`(CodeQL), `request-review`(Codex 요청).
  - 저장소가 public 이라 표준 러너(`ubuntu-latest`)의 Actions 시간은 무료다. private 으로 바꾸면 월 무료 시간(2,000분) 한도가 생기고, 다 쓰면 CI 가 "recent account payments have failed or your spending limit needs to be increased" 로 1초 만에 실패한다(코드 문제 아님). 그때는 로컬에서 `./gradlew test jooqVerify` 를 직접 돌려 확인한다(pre-push 는 포맷·컴파일만 본다).
- **CodeQL**: 미검토 발견이 1건이라도 있으면 체크가 실패한다. 검토를 마친 발견은 `.github/codeql-accepted.json` 에 규칙·파일·이유로 적으면 실패에서 빠진다(#90, 2026-11-23 검토한 7건 등록). PR 실행은 바뀐 줄의 발견만 보고, 전체는 main push·주간 실행에서 본다. 결과는 Actions 실행의 SARIF 아티팩트(`codeql-sarif-java-kotlin`)로 본다(`gh run download <run> -D <dir>`). 사용자 입력(헤더·URI·요청 값·예외 문자열)을 로그에 넣을 때는 `com.stowbase.common.util.LogSafe.of(...)` 로 감싼다. CSRF 규칙은 오탐이라 제외했다.
- **프론트 오류 응답 모양**: `api.js` 는 오류 때 서버 본문(`ApiExceptionResponse`: `result, code, errorCode, message`)을 돌려준다. HTTP 상태는 `res.code` 로 보고, **`res.status` 는 없다**.
- **잠금 순서 규칙**(쓰기 경로를 새로 만들면 반드시): 소유자 사용자 행 → 이름 정할 자리(부모 폴더) → 대상 → 하위. 리소스 행 뒤에 사용자 행을 잡으면 교착이 생긴다(PR #27). as-built §4.
- **스토리지 호출은 트랜잭션 밖**(AGENTS·as-built 규칙).
- **업로드 실패 사유**(`fail_reason`, varchar 라 값 추가에 마이그레이션 불필요): 지표 `stowbase_upload_session_ended_total{reason}` 은 enum 값을 모두 미리 만든다. 새 사유를 넣으면 as-built 의 목록도 고친다.
- **커밋·PR 서식**: 커밋 메시지 끝에 `Co-Authored-By` 줄, PR 본문 끝에 Claude Code 표시. 응답·리뷰는 한국어로 한다.
- **로컬 stash**(Windows PC): `stash@{0}` 은 이미 main 에 머지된 PR #8(관측) 작업본 사본이다. 필요 없으면 `git stash drop`.

## 5. 로컬 환경 메모 (Windows)

### 5-1. 클라우드 컨테이너(Linux)에서 이어갈 때 (2026-12-10·11)
- 로캘이 POSIX 면 Gradle 9 테스트 리포트가 한글 이름 파일을 못 만든다 → `LC_ALL=C.UTF-8`.
- 기본 `java` 가 21 이어도 Gradle 툴체인(foojay)이 JDK 25 를 `~/.gradle/jdks` 에 받아 빌드·테스트한다. 옛 Maven 커밋(Boot 3.5)은 JDK 21 + `mvn -o package -DskipTests -Dfrontend.skip=true`.
- Docker 데몬이 꺼져 있으면 `sudo dockerd` 로 띄운다(Testcontainers 통합 테스트·부하 테스트에 필요). Docker Hub 가 429 를 내면 `quay.io/rockylinux` 이미지를 쓴다. 컨테이너 안 dnf 는 프록시 CA 가 필요하다.
- JDK 25 동시성 테스트는 `-XX:ActiveProcessorCount=2` 로 CI(2 vCPU) 상황을 재현할 수 있다.
- 부하 테스트(결과 7·8 의 2026-12-10·11 측정):
  - PG `postgres:18.6-alpine`(15440)·RustFS `rustfs/rustfs:1.0.0`(19010)을 `docker run` 으로 띄우고 버킷은 `curl --aws-sigv4 "aws:amz:us-east-1:s3" --user <key>:<secret> -X PUT http://localhost:19010/<버킷>` 으로 만든다.
  - 앱은 `bootJar` jar 를 `.run/StowbaseAPI (loadtest).run.xml` 의 프로그램 인자로 띄운다(트레이스 agent 없이). 필수 키 3개(`STOWBASE_JWT_SECRET_KEY`·`STOWBASE_SMTP_AES_SECRET_KEY`·`STOWBASE_DOWNLOAD_SECRET_KEY`)는 측정용 임시 값을 환경변수로, `--STOWBASE_LICENSE_ENFORCEMENT_ENABLED=false`.
  - k6 는 v1.2.0 리눅스 바이너리(GitHub 릴리스). 실행 스크립트는 결과 폴더의 `run-dlc-linux.sh`(동시 다운로드 단계)·`run-k6-linux.sh`(한 번 + 2초 샘플).
  - seed 사용자 할당량은 100MB 라 128MB 다운로드 파일을 못 올린다 → `UPDATE tb_user SET total_quota_byte=2147483648 WHERE user_id LIKE 'lt-user-%'`.
  - 업로드 측정은 배치 스케줄러를 끄고 돌려 지운 객체가 RustFS 에 쌓인다(stress 한 번에 약 30GB). 디스크가 차면 `--STOWBASE_SCHEDULER_BATCH_ENABLED=true` 로 잠깐 띄워 삭제 대기열을 비운다.
  - 측정 순서에 따라 먼저 돈 jar 가 예열이 덜 돼 처리량이 낮게 나온다 → smoke 로 예열하거나 처음 단계를 다시 잰다.

### 5-2. Windows PC
**PC 마다 다르다.**
- 두 번째 PC(2026-11-20 저녁 작업)
  - 기본 `java` 가 25 다. 프로젝트도 JDK 25 라 `JAVA_HOME` 을 따로 지정하지 않는다(예전엔 21 을 지정했다).
  - 빌드는 Gradle Wrapper(`StowbaseAPI/gradlew.bat`)라 Maven·Gradle 설치가 필요 없다. 처음 한 번은 온라인으로 돌려 의존성을 받는다. 그 뒤로는 `--offline` 이 된다.
  - 예: `./gradlew --offline test --tests '*S3BucketInitializerTest'`
  - Docker·Python 이 없다. 통합 테스트는 PR CI 로, YAML 은 눈으로 확인했다.
- 첫 번째 PC: 예: `./gradlew test --tests '*UploadChunkIntegrationTest'`
- 업로드 관련 주요 테스트:
  - 백엔드: `UploadChunkIntegrationTest`, `UploadWriteIntegrationTest`, `UploadSessionWriterTest`, `UploadContentInspectorTest`, `DefaultUploadSessionRepositoryTest`
  - 다운로드: `ApiGlobalExceptionHandlerTaskRejectedTest`, `CommittedResponseExceptionResolverTest`, `StreamingAsyncConfigTest`(Docker 없이 돈다)
  - 스토리지 초기화: `S3BucketInitializerTest`(Docker 없이 돈다)
  - 프론트: `StowbaseFront` 에서 `node --test tests/scripts/chunk-upload.test.mjs`(가짜 서버 22건)
- 통합 테스트는 Testcontainers(PG 18·RustFS `rustfs/rustfs:1.0.0`, `common/TestS3Container`)를 쓰므로 Docker 가 필요하다. 테스트 S3 는 test 프로필이 공용 RustFS 컨테이너를 띄워 `storage.connection.*` 를 덮어쓴다(사내 Ceph 에 닿지 않음). 전체 테스트는 PR CI(`ci.yml` 의 backend job, 리눅스, 약 15분)가 돌린다. 로컬 전체 실행은 약 20분(`./gradlew test`).
  - 테스트 데이터는 `common/StowbaseFixtures` 로 `@Transactional` 테스트 안에서 만들고 롤백한다. 공용 기준 데이터(Flyway testdata)는 두지 않는다.
  - 예전에 전체 실행에서만 흔들리던 `StorageDeletionSchedulerTimingIntegrationTest` 는 CI 결과로 계속 지켜본다.
- jOOQ 재생성: `./gradlew jooqCodegen`. 임시 PG 는 Testcontainers 가 띄우고 치우며, 생성기는 JDK 17 툴체인으로 돌아 `"this-escape"` 토큰이 생기지 않는다(Maven 시절의 docker-maven-plugin·토큰 수동 삭제는 필요 없다).
- 동시성(교착) 회귀 테스트 패턴: `ResourceNamingLockConcurrencyIntegrationTest` 의 `race()`. 수정을 잠시 끄고 실패하는지 확인한 뒤 원복하는 식으로 검증해 왔다.
- Windows CRLF 파일은 `sed` 여러 줄 치환이 잘 안 된다. Edit 도구나 node 스크립트로 고친다(node 에서는 줄바꿈을 `String.fromCharCode(13,10)` 로 맞춘다).

## 6. 작업 방식(지금까지)
- 단계마다 worktree·브랜치 → 관련 테스트 → 커밋(작업 파일만) → PR → Codex 리뷰·CodeQL·CI 확인·반영 → 사용자 승인 후 머지 → worktree·브랜치 제거
- 문서는 코드와 같은 PR 에서 as-built·todo 를 고친다(끝난 todo 는 `[x]` + PR 번호). 이 인계 파일의 §2·§3 도 함께 고친다.
