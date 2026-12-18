# 하네스(Claude Code·Codex·CI) 다음 할 일

지금 있는 것과 앞으로 해 볼 만한 것. 항목마다 **새 세션에 그대로 붙여 넣을 명령**을 둔다(세션 하나 = 항목 하나, PR 하나).

## 지금 있는 것 (2026-12-15, #162·#163 기준)

| 층 | 구성 |
|---|---|
| 지침 | `AGENTS.md`(Claude·Codex 공통, 리뷰 가이드 P0~P2·보안 체크리스트), `CLAUDE.md` = `@AGENTS.md` |
| 차단 훅 | `guard-bash.sh`(강제 push·`.env` 읽기·보호 파일 쓰기·디렉터리째 삭제, `rm -rf` 확인), `guard-files.sh`(Edit·Write 보호 경로), `guard-secrets.sh`(Read·Grep `.env`) |
| 보조 훅 | `format-changed.sh`(palantir 포맷), `remind-jooq.sh`(마이그레이션 → 재생성 알림), `remind-openapi.sh`(API 컨트롤러·DTO → 재내보내기 알림), `session-start.sh`(git 훅 켜기), `notify-discord.sh`(승인 대기·완료) |
| 훅 테스트 | `test-hooks.sh` 208건, CI `hooks` 잡 |
| 서브에이전트 | `reviewer`(커밋 전 리뷰, 수정 금지) |
| 스킬 | add-api-endpoint, add-mcp-tool, add-message, add-migration, concurrency-repro, run-load-test, steward(PR 진행) |
| git 훅 | `.githooks/pre-push`(바뀐 쪽만) — 백엔드: spotlessCheck·test·jooqVerify(Docker 가 없으면 spotlessCheck·컴파일만), 프론트: lint·`node --test`(build 없음) |
| CI | changes 필터 → backend(마이그레이션 수정 검사·spotless·test·bootJar·jooqVerify) / frontend / hooks → `ci-passed`, CodeQL, 의존성 잠금 |
| Codex | PR 열기·Ready 때 자동 리뷰 + `codex-review-on-push.yml`(push 마다 `@codex review`) |

## 할 일

우선순위: **A = 효과 크고 작다**, B = 효과 크지만 설계 필요, C = 있으면 좋음.

### A

- [x] (#166) **A1. PR 진행 규칙 스킬(`steward`)**
  - 왜: Claude Code 원격 세션의 PR 구독 안내(구독 시 오는 `subscription.created` 이벤트, 2026-12 기준)가 "PR 이벤트를 처리하기 전에 `.claude/skills/steward/SKILL.md` 가 있으면 읽으라"고 한다. 지금 규칙(드래프트로 올리기, 한국어 답글+푸터, 지적은 재현 후 수정, **Codex 라운드 상한**, 머지는 사용자 승인 뒤, 머지 후 스레드 resolve·구독 해제)이 대화에만 있어 세션마다 다시 말해야 한다. #162 는 Codex 라운드가 6번 넘게 돌았다.
  - 어디: `.claude/skills/steward/SKILL.md`
  - 끝: 새 세션에서 "PR 올리고 지켜봐줘"만으로 같은 절차를 따른다.
  - 명령:
    ```
    .claude/skills/steward/SKILL.md 를 만들어줘. PR 을 올리고 지켜볼 때의 규칙을 정리한다:
    드래프트로 올리기(PR 템플릿 Summary/Notes), Ready 전환 시 Codex 자동 리뷰, 지적은 재현한 뒤에만 수정하고 스레드에 한국어로 답(푸터 포함),
    같은 PR 에서 Codex 라운드가 3번을 넘으면 남은 P2 는 후속 PR 로 모으자고 사용자에게 제안, 보안 지적은 사용자 결정 전 resolve 금지,
    머지는 사용자가 그 PR 에 대해 승인했을 때만(merge commit), 머지 후 스레드 resolve·구독 해제·점검 예약 삭제.
    AGENTS.md 의 반복 작업 목록에도 추가해줘. reviewer 서브에이전트 리뷰 후 드래프트 PR.
    ```

- [x] (#169) **A2. OpenAPI 재내보내기 알림 훅(`remind-openapi.sh`)**
  - 왜: 컨트롤러·DTO 를 바꾸고 `openapiExport` 를 잊으면 `OpenApiExportTest` 가 실패한다. jOOQ 처럼 고칠 때 바로 알려 주면 테스트 왕복이 준다.
  - 어디: `.claude/hooks/remind-openapi.sh`, `.claude/settings.json` PostToolUse **`Edit|Write`**(remind-jooq 는 새 파일이라 `Write` 만 — 이건 기존 파일 수정이 대부분), `test-hooks.sh`
  - 대상 경로: `DriveAPI/src/main/java/com/thinkfree/drive/api/v1/**/{controller,request,response}/**`, `api/page/{request,response}/**`, 응답에 쓰이는 도메인 `*/dto/**`
  - 알림 정책: remind-jooq 처럼 **상태 없이 매번** 알린다(머리 주석: 이미 알렸는지로 판단하면 두 번째 변경을 놓친다). 다만 메시지는 한 줄로 짧게.
  - 끝: 위 경로 편집 시 "`cd DriveAPI && ./gradlew openapiExport`" 안내, 다른 경로는 조용. 훅 테스트 통과.
  - 명령:
    ```
    remind-jooq.sh 를 참고해 remind-openapi.sh 를 만들어줘. PostToolUse matcher 는 Edit|Write.
    대상: DriveAPI/src/main/java/com/thinkfree/drive/api/v1/**/{controller,request,response}/**, api/page/{request,response}/**, 응답에 쓰이는 도메인 */dto/**
    (실제 패키지를 먼저 확인). 편집하면 "cd DriveAPI && ./gradlew openapiExport" 한 줄 안내, 상태 없이 매번(remind-jooq 머리 주석의 이유).
    settings.json 등록, test-hooks.sh 에 알림·무알림 사례 추가.
    ```

- [x] (#166) **A3. Codex 리뷰 범위 지침**
  - 왜: 훅(`guard-bash.sh`)처럼 **한계를 명시한 가드레일**에 Codex 가 우회 형태를 끝없이 찾는다(#162 에서 6라운드 이상). 지침으로 "문서화된 한계 밖의 우회는 P2 이하, 한 번에 모아서"를 알려 두면 라운드가 준다.
  - 어디: `AGENTS.md` Review guidelines
  - 끝: 하네스 PR 에서 Codex 지적이 한계 주석 범위 안으로 모인다.
  - 명령:
    ```
    AGENTS.md Review guidelines 에 하네스(.claude/hooks, .githooks) 리뷰 기준을 추가해줘:
    훅은 실수를 막는 가드레일이고 최종 방어는 CI 라서, 각 스크립트 머리 주석의 "한계"에 적힌 형태(변수·별칭·bash -c·python 등)는 지적하지 않는다.
    그 밖의 우회는 흔히 쓰는 형태만 P2 로, 한 리뷰에 모아서. 오탐(일상 명령이 막힘)은 P1.
    ```

- [x] (#170) **A4. 하위 폴더 지침(`DriveFront/AGENTS.md`)**
  - 왜: 프론트 규칙(테넌트 경로: `next/router`·`next/link`·`window.location` 금지, MSW, 메시지 3개 언어, TS 전환 규칙)이 루트 지침에 섞이거나 빠져 있다. 하위 폴더 `CLAUDE.md` 는 그 폴더 파일을 다룰 때만 읽혀 컨텍스트를 아낀다.
  - 어디: `DriveFront/AGENTS.md` + `DriveFront/CLAUDE.md`(`@AGENTS.md`), 루트 `AGENTS.md` 에서 프론트 세부를 옮김. Codex 도 하위 `AGENTS.md` 를 읽는다.
  - 끝: 프론트 작업 세션이 테넌트 경로 규칙을 따른다. 루트 보안 체크리스트는 그대로.
  - 명령:
    ```
    DriveFront/AGENTS.md 와 DriveFront/CLAUDE.md(@AGENTS.md)를 만들어줘. eslint.config.mjs·utils/tenantPrefix·hooks/useRouter·tests/scripts·msw 설정을 읽고
    프론트 전용 규칙(테넌트 경로 이동, API 호출은 apis/* 경유, 메시지 ko/en/es, 테스트 실행법, 빌드 확인법)을 정리. 루트 AGENTS.md 에는 링크를 남기되,
    보안 체크리스트의 "프론트엔드" 항목은 루트에 그대로 둬(reviewer 서브에이전트·Codex 가 루트 체크리스트를 기준으로 본다).
    docs/design/typescript-migration.md 의 전환 규칙은 "전환 중" 절로.
    ```

- [x] (#171) **A5. 권한 허용 목록 정리**
  - 왜: 읽기 전용 명령(`git log`, `gh api … GET`, `./gradlew test` 등)에도 확인을 묻는다.
  - 어디: `.claude/settings.json` `permissions.allow`
  - 끝: 자주 쓰는 읽기·테스트 명령은 묻지 않고, 쓰기·push·삭제는 그대로 묻는다.
  - 명령: Claude Code 내장 스킬 `/fewer-permission-prompts` 를 실행하고, 제안된 허용 목록에서 쓰기·push·삭제·`.env` 관련이 없는지 검토해 PR.

- [ ] **A6. 클라우드 세션 환경 설정 스크립트**
  - 왜: 클라우드 세션은 매번 새 컨테이너라 Gradle·npm 의존성을 다시 받고, Docker 가 없어 `jooqCodegen`·Testcontainers 테스트가 skip 된다.
  - 어디: Claude Code 환경 설정(저장소 밖, 사람 승인 필요) — setup script 에 JDK 25·Node 22·`./gradlew dependencies`·`npm ci`, 가능하면 Docker.
  - 끝: 새 세션 첫 `./gradlew test` 가 의존성 다운로드 없이 시작.
  - 명령:
    ```
    이 저장소용 클라우드 환경 setup script 를 만들어줘(저장소 커밋이 아니라 환경 설정 변경이라 승인을 물어봐). 먼저 지금 컨테이너에서 각 단계(JDK·Node 확인, gradle 의존성, npm ci, docker 가능 여부)를 직접 돌려 보고,
    돈 것만 스크립트에 넣어 환경 업데이트를 제안해줘.
    ```

### B

- [ ] **B1. 보안 리뷰 서브에이전트(`security-reviewer`)**
  - 왜: `reviewer` 는 전체를 본다. 테넌트 격리(IDOR, 쿼리·캐시 키·스토리지 경로의 테넌트 식별자)는 이 프로젝트 P0 이라 체크리스트만 보는 전용 리뷰가 놓침을 줄인다.
  - 어디: `.claude/agents/security-reviewer.md`. AGENTS.md 보안 체크리스트를 그대로 기준으로. 컨트롤러·리포지토리·캐시·스토리지가 바뀐 변경에서만 `reviewer` 와 병렬로.
  - 끝: 과거 보안 수정 PR 의 수정 전 커밋을 주면 그 결함을 지적한다(PR 설명에 결과 첨부). AGENTS.md 에 언제 부르는지 명시.
  - 명령:
    ```
    .claude/agents/security-reviewer.md 를 만들어줘. AGENTS.md 의 보안 체크리스트(테넌트 격리, 스토리지 경로, 인젝션, SSRF, 인증·토큰, 민감정보)만 보고,
    실제 악용 경로가 있는 것만 P0~P2 로. 도구는 Read·Grep·Glob·Bash(읽기). AGENTS.md 에 "컨트롤러·쿼리·캐시·스토리지 변경 시 reviewer 와 함께" 추가.
    최근 머지된 보안 관련 PR 하나로 시험해 결과를 PR 설명에 붙여줘.
    ```

- [ ] **B2. CI 실패 조사 스킬(`debug-ci`)**
  - 왜: CI 가 빨갛게 되면 매번 `gh api` 로 run·job·로그를 찾는 절차를 반복한다. 이 환경은 `gh run` 등 일부 명령이 막혀 있어 REST 경로를 알아야 한다.
  - 어디: `.claude/skills/debug-ci/SKILL.md` — check-runs → job 로그(`actions/jobs/{id}/logs`) → 실패 테스트 추출 → 로컬 재현 명령 → base 에서도 실패하는지 비교 → 재실행은 1회만.
  - 끝: 최근 실패한 CI run 하나로 스킬대로 원인·재현 명령까지 뽑아 PR 설명에 첨부.
  - 명령: `CI 실패를 조사하는 스킬 .claude/skills/debug-ci/SKILL.md 를 만들어줘. gh api REST 만 써서(check-runs, jobs logs) 실패 단계·테스트를 뽑고, 로컬 재현 명령, base 브랜치 비교, flaky 판정 규칙(재실행 1회)까지.`

- [ ] **B3. 앱 실행·화면 확인 스킬(`run-drive`)**
  - 왜: 프론트 변경을 빌드만 보고 넘긴다. MSW 모드나 백엔드+프론트를 띄워 Playwright 스크린샷으로 확인하면 TS 전환·화면 PR 의 회귀를 잡는다.
  - 어디: `.claude/skills/run-drive/SKILL.md` — MSW 모드(`npm run dev` + mock), 전체 모드(docker compose + bootRun + dev), Playwright 로 로그인·파일 목록 스크린샷.
  - 끝: 새 세션이 스킬만 보고 MSW 모드 스크린샷 3장을 만든다(PR 에 첨부). 전체 모드는 Docker 가 있는 환경에서만이라고 명시.
  - 명령: `DriveFront 를 MSW 모드로 띄워 Playwright 로 주요 화면(로그인, 파일 목록, 업로드 대화상자) 스크린샷을 찍는 절차를 확인하고 .claude/skills/run-drive/SKILL.md 로 정리해줘. 실제로 한 번 돌려서 스크린샷을 PR 에 붙여.`

- [ ] **B4. 사람이 부르는 오토픽스(`@claude` 멘션)**
  - 왜: 세션 밖에서 급한 수정. **완전 자동은 하지 않는다**(Codex ↔ 수정 봇 루프, 오탐 수정, 보안 지적 누락 — 2026-12-15 논의).
  - 어디: `.github/workflows/claude.yml`(`anthropics/claude-code-action`), secret(Anthropic API 키 또는 OAuth 토큰). 트리거는 `@claude` 멘션 + `author_association` 이 OWNER/MEMBER/COLLABORATOR 일 때만, `contents: write` 는 PR 브랜치만, main push 금지, fork PR 제외. 봇 push 가 CI 를 다시 돌리도록 토큰 선택(GITHUB_TOKEN 이면 안 돈다).
  - 끝: PR 에 `@claude 이 지적 고쳐줘` → 수정 커밋, 외부 사용자 멘션은 무시.
  - 명령:
    ```
    claude-code-action 으로 @claude 멘션 워크플로를 설계해줘(아직 만들지 말고 설계 문서 먼저 docs/design/claude-action.md).
    트리거 제한(쓰기 권한자만), 권한 최소화, fork PR 제외, 봇 push 후 CI 재실행 방식, 우리 .claude 훅이 CI 실행에도 적용되는지, 비용 상한, Codex 와의 루프 방지.
    ```

- [ ] **B5. TS 전환용 훅·검사**
  - 왜·어디: `docs/design/typescript-migration.md` §7 그대로(생성 타입 보호, `remind-api-types.sh`, pre-push typecheck, CI 경로 필터에 `docs/openapi/`).
  - 끝: TS 0·1단계 PR 에 포함, `test-hooks.sh` 사례 추가, `docs/openapi` 만 바꾼 PR 에서 frontend 잡이 돈다.
  - 명령: TS 0단계를 시작할 때 `docs/design/typescript-migration.md 0단계를 진행해줘. §7 하네스 반영도 같은 PR 에.`

### C

- [ ] **C1. 상태 줄**
  - 왜: 지금 브랜치·열린 PR·CI 상태를 대화 밖에서 바로 본다. 어디: 사용자 설정(`/statusline`, 저장소 밖).
  - 끝: 상태 줄에 브랜치·변경 수·열린 PR 번호. 명령: `/statusline 브랜치, git 변경 수, 현재 브랜치의 열린 PR 번호를 보여줘`
- [ ] **C2. 비밀값 push 차단**
  - 왜: `.env`·키가 실수로 커밋되면 이력에 남는다. 어디: GitHub 저장소 설정 → Code security → secret scanning push protection(사람이 켬). 로컬은 선택으로 `gitleaks` 를 pre-push 에.
  - 끝: 설정 화면에서 켜짐 확인(이 파일에 날짜 기록).
- [ ] **C3. 읽기 전용 DB MCP**
  - 왜: 로컬 Postgres 의 쿼리 계획·인덱스 조사를 대화 안에서. 어디: `.mcp.json`(로컬 전용, 읽기 전용 계정), 운영 DB 는 연결하지 않는다.
  - 끝: 읽기 전용 계정으로 `EXPLAIN` 조회 성공, 쓰기 쿼리 거부 확인.
- [ ] **C4. 훅 실행 시간 측정**
  - 왜: `guard-bash.sh` 가 Bash 명령마다 python·git 을 부른다. 어디: `guard-bash.sh` 의 `main_migrations()`·`git_top()`.
  - 끝: 명령 100개 평균 시간을 재서 기록, 100ms 를 넘으면 `git ls-tree` 결과를 캐시.

## 진행 방법

1. 새 세션을 연다(이 저장소, 브랜치는 세션이 정한다).
2. 위 항목의 "명령"을 붙여 넣는다. 앞에 한 줄: `docs/todo/harness.md 의 A1 을 진행해줘.`
3. PR 을 연 뒤 **추가 커밋**으로 이 파일의 체크박스를 `[x] (#PR 번호)` 로 바꾼다(번호는 PR 을 열어야 나온다).
