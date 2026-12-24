# AGENTS.md

AI 코딩 도구(Codex 등)가 이 저장소에서 작업·리뷰할 때 참고하는 지침.

## 프로젝트 맥락
- Java 25, Spring Boot 4.2(Jackson 3), JPA와 jOOQ를 함께 사용 (조회·upsert·배치는 jOOQ)
- 빌드: Gradle(Kotlin DSL, `StowbaseAPI/build.gradle.kts`) — `StowbaseAPI/gradlew` Wrapper 로 실행
- 의존성·플러그인 버전: `StowbaseAPI/gradle/libs.versions.toml`(버전 카탈로그) 한 곳에서 관리. 버전 없는 항목은 Spring Boot BOM 관리
- 의존성 잠금: 전이 의존성까지 `StowbaseAPI/gradle.lockfile` 에 고정한다. 의존성·버전을 바꾸면 `cd StowbaseAPI && ./gradlew dependencies --write-locks` 로 다시 쓰고 같은 커밋에 넣는다(안 하면 빌드가 잠금 불일치로 실패한다)
- PostgreSQL, Redis, ShedLock 분산 스케줄러, Flyway 마이그레이션
- S3 호환 스토리지(AWS S3, Ceph RGW, RustFS, MinIO)
- 멀티 테넌트 구조
- `StowbaseAPI/` 백엔드, `StowbaseFront/` React(Vite) 프론트엔드, `StowbaseInstaller/` 설치·배포
- 프론트 전용 지침(테넌트 경로·API 호출·메시지·확인 방법)은 `StowbaseFront/AGENTS.md` 에 있다

## 백엔드 패키지 구조
`com.stowbase` 아래를 업무 모듈로 나눈다. 아래 표의 왼쪽 모듈은 "참조할 수 있는 모듈"만 참조한다.

| 패키지 | 담는 것 | 참조할 수 있는 모듈 |
|---|---|---|
| `common` | 업무를 모르는 기술 공통 | 없음 |
| `audit` | 감사 로그 기록·보존·조회 | common |
| `platform` | 라이선스·브랜딩·베이스 도메인·시스템 설정 | + audit |
| `identity` | 사용자·테넌트·인증·SSO·MFA·OAuth2·API 키 | + platform |
| `notification` | 알림·메일·SMTP | + identity |
| `drive` | 파일·폴더·공유·권한·휴지통·버전·업로드·용량·스토리지·웹오피스 | + notification |
| `content` | 문서 AI·개인정보·악성코드 검사·썸네일·OCR | + drive |
| `mcp`·`openapi`·`scheduler`·`bootstrap` | 여러 모듈을 부르는 진입점 | 제한 없음(다른 모듈은 이들을 참조하지 않는다) |

- 컨트롤러와 요청·응답은 모듈의 `adapter.in.web` 에 둔다(URL 은 패키지와 무관)
- 모듈 사이 방향은 `ModularityTest`(Spring Modulith, 허용 방향은 각 모듈의 `package-info.java`), 모듈 안쪽과 `common` 은 `ArchitectureTest`(ArchUnit)가 검사한다. 기존 위반 목록(`src/test/resources/modulith`·`archunit`)은 줄이기만 하고 늘리지 않는다
- 테이블은 한 모듈이 소유한다. 쓰기는 소유 모듈만 하고, 조인해서 읽는 것은 위 표에서 소유 모듈을 참조할 수 있는 모듈만 한다. `TableOwnershipTest` 가 검사한다(엔티티 없이 테이블을 추가하면 여기에 소유 모듈을 적는다)
- 아래층이 위층에 일을 시켜야 하면 아래층에 인터페이스를 두고 위층이 구현하거나(예: `UserDataCleaner`), 이벤트를 발행한다(예: `ProfileImagesDeletedEvent`)
- 클래스를 옮길 때 문자열로 적힌 이름(포인트컷, JPQL `select new`, SpEL, `jooq-codegen.xml`)도 함께 고친다. 포인트컷은 패키지 대신 어노테이션으로 잡는다

## 명령어
- 백엔드 테스트: `cd StowbaseAPI && ./gradlew test`
- 프론트 검사: `cd StowbaseFront && npm run lint && npm run typecheck && node --test "tests/scripts/*.test.*"` (Node 22.18+, 버전은 `StowbaseFront/.nvmrc`)
- 프론트 API 타입: `docs/openapi` 를 다시 내보냈으면 `cd StowbaseFront && npm run api:types` 로 `StowbaseFront/types/*.gen.ts` 를 다시 만들어 같은 커밋에 넣는다. 생성 파일은 손으로 고치지 않는다. CI·pre-push 가 drift 를 검사한다
- 포맷: `cd StowbaseAPI && ./gradlew spotlessApply` — main 대비 바뀐 Java 파일만 palantir-java-format 으로 맞춘다. CI 가 `spotlessCheck` 로 검사한다
- jOOQ 재생성(스키마 변경 시만, Docker 필요): `cd StowbaseAPI && ./gradlew jooqCodegen` — 생성 코드(`src/main/jooq`)는 손으로 고치지 않는다. `jooqVerify`(`check`·CI 포함)가 커밋된 생성 코드와 재생성 결과가 다르면 실패한다
- main 에 있는 마이그레이션을 고치거나 지우면 CI 가 실패한다(정말 필요하면 PR 에 `allow-migration-edit` 라벨, 적용된 DB 마다 `flyway repair`)
- 설치본 nginx(`StowbaseInstaller/compose/stowbase/template/nginx`): 설정 검사는 `bash StowbaseInstaller/compose/stowbase/template/nginx/test/run.sh`(Docker 필요). `/api` 밖에 컨트롤러 경로를 만들면 `conf.d/stowbase.conf` 의 백엔드 경로 정규식에도 넣는다(빠뜨리면 `NginxBackendPathsTest` 실패)
- OpenAPI 문서: `cd StowbaseAPI && ./gradlew openapiExport` — `docs/openapi/*.json` 은 손으로 고치지 않는다. 컨트롤러·DTO 를 바꾸고 다시 내보내지 않으면 `test`(`OpenApiExportTest`)가 실패한다
- main 에 있는 Flyway 마이그레이션은 고치지 않고 새 V 파일을 만든다
- `.env`(와 `.env.local` 등 변형)는 읽지 않는다. 셸(`cat` 등)로도 열지 않는다. 필요한 키는 `.env.example` 로 확인하고, 없으면 `.env.example` 을 복사해 로컬 개발 값만 채운다. 운영·외부 서비스 비밀값은 사람에게 요청한다
- push 전 검사: `git config core.hooksPath .githooks` 로 켜는 `.githooks/pre-push` 가 바뀐 쪽(StowbaseAPI·StowbaseFront)만 검사한다. 백엔드는 포맷·컴파일만 보고 전체 테스트는 CI 가 돌리므로, 바꾼 코드와 관련된 테스트는 push 전에 골라 돌린다. Claude Code 는 세션 시작 훅이 자동으로 켠다. `--no-verify` 등으로 우회하지 않는다. 실패하면 원인을 고친다
- Claude Code 훅(`.claude/hooks/`)이나 `.githooks/pre-push` 를 바꾸면 `bash .claude/hooks/test-hooks.sh` 로 판정 사례를 확인하고, 규칙을 바꿨으면 사례도 고친다(CI 가 돌린다)
- 커밋·push 전 리뷰: Claude Code 는 `reviewer` 서브에이전트(`.claude/agents/reviewer.md`)로 변경분을 리뷰받는다. 컨트롤러·권한 검사·쿼리·캐시·스토리지·인증/토큰·MCP 도구 등 아래 "보안 체크리스트" 항목에 닿는 변경이면 `security-reviewer`(`.claude/agents/security-reviewer.md`)도 함께(병렬로) 부른다
- 반복 작업 절차는 `.claude/skills/` 에 있다(마이그레이션, API·MCP 도구 추가, 동시성 재현, 부하 테스트, 다국어 메시지, PR 올리기·지켜보기·머지(`steward`))

## Review guidelines
- 리뷰 코멘트와 요약은 반드시 한국어로 작성
- 우선순위 (높은 순)
  1. 버그, 예외 처리 누락, null 처리
  2. 보안: 권한 검사 누락, 테넌트 간 데이터 노출, 입력 검증 (아래 보안 체크리스트)
  3. 트랜잭션 경계, 동시성(락, 중복 처리, 재시도)
  4. 스토리지(S3 호환): 멀티파트 업로드 중단 시 정리, 삭제 큐 처리, 대용량 파일 메모리 사용
  5. DB: Flyway 마이그레이션 호환성, 인덱스, N+1 쿼리
  6. 테스트 누락
- 멀티 테넌트 구조이므로 쿼리·캐시 키·스토리지 경로에서 테넌트 식별자 누락을 특히 주의
- 생략할 것: 네이밍, 포맷팅, 취향 수준의 리팩터링 제안, 이미 동작하는 코드에 대한 대안 제시

### 하네스 리뷰 기준
`.claude/hooks/`·`.githooks/` 는 실수를 막는 가드레일이고 최종 방어는 CI(jooqVerify·OpenApiExportTest·마이그레이션 수정 검사)와 GitHub Ruleset 이다.
- 각 스크립트 머리 주석의 "한계"에 적힌 형태(변수·별칭·`bash -c` 문자열·python 등 목록 밖 프로그램)로 우회하는 것은 지적하지 않는다
- 그 밖의 우회는 실제로 흔히 쓰는 명령 형태만 P2 로, 한 리뷰에 모아서 지적한다
- 오탐(일상적인 명령·편집이 막히거나 확인을 묻는 것)은 작업을 멈추게 하므로 P1

### 보안 체크리스트
변경된 코드가 아래 항목에 닿으면 반드시 확인한다. 의존성 CVE·시크릿 커밋·일반 taint 패턴(SQL 인젝션 등)은 Dependabot·secret scanning·CodeQL 이 따로 잡으므로, 여기서는 이 프로젝트 도메인 로직에 집중하고 실제로 악용 가능한 경로가 있는 것만 지적한다.

- 권한·테넌트 격리
  - 컨트롤러·서비스에서 받은 리소스 ID(파일, 폴더, 공유, 업로드 세션 등)를 조회할 때 현재 사용자의 테넌트·소유권·공유 권한을 함께 검증하는지. ID 만으로 조회한 뒤 권한 확인을 빠뜨리면 IDOR(P0)
  - jOOQ·JPA 쿼리의 WHERE 에 테넌트 조건이 있는지. 관리자·배치·스케줄러(ShedLock) 경로도 의도치 않게 전 테넌트를 대상으로 하지 않는지
  - Redis 캐시 키·락 키에 테넌트 식별자가 포함되는지
  - 관리자 전용 API 가 Security 설정에서 실제로 보호되는지(경로 패턴 누락, `permitAll` 추가)
- 스토리지(S3 호환)
  - object key·경로를 만들 때 사용자 입력(파일명, 폴더명, 경로)이 그대로 들어가 `../`, 절대경로, 다른 테넌트 prefix 로 벗어날 수 있는지
  - 다운로드 응답의 `Content-Disposition` 파일명 인코딩, `Content-Type` 을 사용자 입력으로 정해 HTML·SVG 가 인라인 실행될 수 있는지
  - 업로드 크기·파트 수 상한 검증, 업로드 세션을 다른 사용자·테넌트가 이어 쓸 수 없는지
- 인젝션
  - jOOQ `DSL.field(String)`, `DSL.condition(String)`, plain SQL 템플릿에 사용자 입력을 문자열로 이어 붙이는지(바인드 변수 사용 여부)
  - 정렬 컬럼·방향을 사용자 입력으로 받을 때 화이트리스트 검증 여부
  - XML 파싱(`DocumentBuilderFactory`, `XMLInputFactory`, Jackson XML) 시 외부 엔티티(XXE) 비활성화 여부
- 외부 호출(SSRF)
  - `RestClient`·HTTP 인터페이스가 사용자·테넌트 설정값(URL, 호스트)으로 요청을 보낼 때 허용 호스트 제한, 내부망·메타데이터 주소(169.254.169.254 등) 차단 여부
- 인증·토큰·세션
  - JWT·OIDC·SSO 처리에서 서명·발급자·audience·만료 검증 누락, `alg` 혼동
  - 공유 링크·티켓·업로드 세션 ID 등 추측 가능한 식별자(순차 ID, 짧은 랜덤) 사용 여부와 만료 처리
  - 비밀번호·TOTP·토큰 비교에 타이밍 안전 비교를 쓰는지
- 민감정보
  - 로그·예외 메시지·API 응답에 토큰, 비밀번호, 시크릿 키, 다른 테넌트 정보가 남는지
  - `application*.yml`·테스트 코드에 실제 키·비밀번호가 들어가는지
- 프론트엔드(`StowbaseFront/`)
  - `dangerouslySetInnerHTML`, 사용자 입력을 그대로 `href`·`window.location` 에 넣는 코드(XSS·오픈 리다이렉트)
  - 토큰을 `localStorage` 등 스크립트 접근 가능한 저장소에 새로 두는지
  - 생성 API 타입(`types/api.gen.ts`)을 `any`·`as` 단언으로 우회하는지, `react-router` 의 이동 API 를 직접 쓰는지(PATH 테넌트 접두 누락)

### 심각도 기준
- P0: 테넌트 간 데이터 노출(쿼리 조건·캐시 키·스토리지 경로에 테넌트 식별자 누락), 권한 우회, 데이터 유실·손상
- P1: 실패 시 정리 누락(멀티파트 abort, 트랜잭션 롤백 등), 경계값 오류(off-by-one, 오버플로), 예외 처리 누락으로 인한 장애, P0 이 아닌 악용 가능한 보안 문제(SSRF, XSS, 아직 유효한 토큰·비밀값의 로그 노출 등). 악용 경로를 확인한 보안 문제는 조건이 좁아도 P2 로 낮추지 않는다
- P2: 성능 저하, N+1, 테스트 누락
- P3(사소한 문제)는 코멘트하지 않음
