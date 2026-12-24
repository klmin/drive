# StowbaseFront/AGENTS.md

`StowbaseFront/` 를 다룰 때 루트 `AGENTS.md` 에 더해 따르는 프론트 전용 지침. 보안 체크리스트(프론트엔드 항목 포함)는 루트에 있다.

## 맥락
- Vite + React Router 정적 빌드(`out/`) — 서버 런타임이 없다. `pages/` 의 파일 경로가 곧 화면 주소다(`pages/drive/index.tsx` → `/drive`, 등록은 `shared/routing/pages.ts` 가 자동으로 한다). `pages/` 에는 화면 파일만 둔다
- 빌드는 화면마다 `{경로}/index.html` 을 만들고 자산은 `_next/static/` 에 둔다(`vite.config.mts`) — nginx 캐시 규칙이 이 경로를 쓰므로 바꾸려면 함께 고친다
- 브라우저에 노출할 빌드 변수는 `VITE_` 로 시작하고 `import.meta.env` 로 읽는다
- TypeScript 전환 중 — `allowJs` 로 JS·TS 가 섞여 있다(아래 "TypeScript 전환")
- 다국어: `use-intl`, 메시지는 `messages/{ko,en,es}.json`

## 폴더 구조
앱은 하나이고 코드는 기능별 폴더로 나눈다. 참조 방향은 `app`·`pages` → `features` → `shared` 한쪽뿐이고 ESLint(`no-restricted-imports`)가 막는다.
- `app/`: 앱 조립 — `main`·`App`, 라우터, 레이아웃·메뉴, 모든 다이얼로그를 등록하는 `GlobalDialog`
- `pages/`: 화면(경로 = 주소). `features`·`shared` 를 쓰고 `app` 은 참조하지 않는다
- `features/{drive,assistant,identity,admin,super-admin}/`: 기능 전용 코드. 다른 기능·`app`·`pages` 를 참조하지 않는다
- `shared/`: 두 기능 이상이 쓰는 부품·훅·`api` 래퍼·테마. `features`·`app`·`pages` 를 참조하지 않는다(예외: `shared/routing/pages.ts` 는 화면 목록을 만들려고 `pages/` 를 glob 으로 읽는다)
- 두 기능이 함께 쓰게 되면 `shared` 로 올리고, 기능끼리 이어야 하면 `app` 이나 화면에서 props 로 넘긴다
- 새 다이얼로그는 여는 기능의 `components/dialog/` 에 두고 `app/GlobalDialog.tsx` 에 등록한다. 여는 쪽은 `openDialog('이름')` 만 쓴다
- ESLint 에서 폴더별로 `no-restricted-imports` 를 더할 때는 `restrictImports` 로 만든다(같은 규칙은 뒤 설정이 통째로 덮어 `react-router` 제한이 사라진다)

## 테넌트 경로
같은 빌드가 SUBDOMAIN(기본)·PATH 두 모드에서 돈다. PATH 모드에서는 모든 화면 URL 과 API 가 `/t/{slug}` 접두를 단다. 접두는 현재 URL 에서 역산한다(`shared/utils/tenantPrefix.ts` 머리 주석).
- 화면 이동은 `@/shared/hooks/useRouter`(React Router 래퍼)만 쓴다. `react-router` 의 `useNavigate`·`useLocation`·`Link` 직접 import 는 ESLint 가 막는다
- 이미지는 `@/shared/components/Image`, 탭 제목은 `@/shared/components/PageHead` 를 쓴다
- 링크·`window.location` 이동은 `tenantHref(path)` 로 감싼다(직접 대입은 ESLint 오류). 현재 경로 비교는 래퍼의 `asPath`(접두를 뗀 값)나 `stripTenantPrefix` 로 한다
- 슈퍼관리자(`pages/superadmin/**`, `features/super-admin/**`, `app/layout/SuperAdminAuthLayout`)는 테넌트 밖 루트 경로라 접두가 없다. 그래서 window.location 경고만 꺼져 있고, 라우터는 똑같이 래퍼를 쓴다
- 접두 없이 이동하는 것이 맞는 곳(API·백엔드가 준 절대 URL, 외부 오피스·SSO URL, 공유 링크의 테넌트 도메인, 테넌트 판별 실패 시 루트 오류 페이지)은 `eslint-disable-next-line no-restricted-syntax -- 이유` 로 표시한다

## API 호출
- `/api/v1` API 는 `@/shared/utils/api` 의 `api`(Get·Post… 메서드 객체)로 부른다. 래퍼가 하는 일:
  - 기준 주소(`.../api/v1`, 테넌트 접두는 `shared/provider/configLoader.ts` 가 넣는다)
  - 역할 헤더 `X-Stowbase-Role`, 401 때 refresh 쿠키로 재발급, 테넌트 오류 처리
  - 로그인 토큰은 HttpOnly 쿠키라 JS 가 다루지 않는다. developers iframe 의 API Key 세션일 때만 `Authorization` 을 붙인다
- 예외(이유가 있어 직접 부른다 — 래퍼로 바꾸지 않는다)
  - SSO 시작 URL 확인: `fetch(..., { redirect: 'manual' })`. axios 는 302 를 따라가 버려 판정할 수 없다(`pages/login`, `pages/oauth2-login`)
  - `/oauth2/**` 처럼 `/api/v1` 밖의 경로: `getDomain()` + axios(`pages/oauth2-login`, `pages/oauth2-consent`)
- 여러 화면이 쓰는 호출은 그 기능의 `features/{기능}/apis/*Api.ts` 에 함수로 모은다
- 반환 모양이 메서드마다 다르다(`Post` 는 본문, 나머지는 axios 응답, 실패는 오류 본문·`null`·`undefined`). `@/shared/utils/apiResponse` 의 `body()` 로 본문에 맞추고 `isApiError` 로 가른다(실패 값은 HTML·Blob 등 `ApiError` 모양이 아닐 수도 있어 필드는 `?.` 로 읽는다). 오류 코드는 `errorCodeOf()` 로 읽는다(`result` 없는 오류 본문도 읽는다)
- 요청·응답 형태는 `docs/openapi/stowbase-api.json` 이 기준이다

## 메시지
- 화면 문구는 하드코딩하지 않고 `messages/{ko,en,es}.json` 세 파일에 같은 키로 넣는다(`add-message` 스킬)

## 확인 방법
- 의존성: `cd StowbaseFront && npm ci`
- 린트: `npm run lint` (ESLint + Prettier — 작은따옴표, 세미콜론. 폴더 전체를 검사한다. `.ts`·`.tsx` 에는 typescript-eslint recommended 도)
- 타입 검사: `npm run typecheck` (`tsc --noEmit`. 옮긴 TS 파일만 검사하고 JS 는 `checkJs: false`)
- 단위 테스트: `node --test "tests/scripts/*.test.*"` (pre-push 가 lint·typecheck 와 이것을, CI 는 build 까지 돌린다. CI·배포 빌드는 Node 22.23.5)
  - 소스는 `tests/scripts/support/hooks.mjs` 로더로 `import('@/...')` 한다. 가짜 모듈은 `register(..., { data: { mocks } })` 로 끼운다
  - `.ts` 는 Node 타입 제거로 읽는다(22.18+). `.tsx`·tsconfig `paths` 는 지원하지 않는다
- E2E(실제 백엔드·nginx, Docker 필요): `tests/e2e/README.md`. 화면 이동·로그인·공유·업로드를 바꾸면 돌린다. CI(`e2e` job)는 웹오피스만 빼고 모두 돌린다
- 빌드: `npm run build`. 결과는 `out/`(`npm run preview` 로 열어 볼 수 있다)
- `npm run perf:dev`: 성능 측정 모드. MSW(`tests/mocks/`)가 리소스 목록 API 만 가짜 대량 자료(500·1000건)로 바꾸고, 나머지 요청은 실제 백엔드로 간다 — 백엔드 없이는 화면이 뜨지 않는다

## TypeScript 전환
계획은 `docs/design/typescript-migration.md`. 0단계(tsconfig·typecheck·테스트 로더)와 1단계(API 타입 생성)는 끝났다.
- `tsconfig.json`: `strict: false` 지만 `strictNullChecks` 는 켜져 있다. `verbatimModuleSyntax`(타입은 `import type`), `erasableSyntaxOnly`(enum·namespace 금지)
- API 타입: `types/api.gen.ts`·`types/public-api.gen.ts` 는 `docs/openapi` 에서 생성한다(`npm run api:types`, openapi-typescript 고정 버전). 손으로 고치지 않는다(훅이 막는다)
  - 백엔드 응답·요청이 바뀌면: `cd StowbaseAPI && ./gradlew openapiExport` → `cd StowbaseFront && npm run api:types` → 같은 커밋. 안 하면 CI·pre-push 의 drift 검사가 실패한다
  - 쓰는 쪽은 `types/api.ts` 의 `Schemas['XxxResponse']`(화면), `Ok<'/api/…', 'get'>`·`Body<…>`(`features/*/apis` 안에서만 경로 문자열)
  - 응답 record 필드는 기본이 `T | null` 이다(설계 §3-3). 값이 꼭 있어야 하면 `as` 로 단언하지 않고 null 검사로 좁힌다. 늘 값이 있는 필드는 백엔드 DTO 에 JSpecify `@NonNull` 을 붙여 좁힌다
- 파일을 옮기거나 이름을 바꿀 때(예: `.js` → `.ts(x)`, 디렉터리 이동)는 그 파일의 `git mv` 만 담은 커밋을 먼저, 내용 변경은 다음 커밋. 판단 단위는 커밋이다 — 한 커밋 안에 같은 파일의 이름 변경과 내용 변경이 함께 있으면 지적하고, 그 파일의 이름 변경만 담은 커밋이 PR 안에서 앞에 있으면 PR 전체 diff 에서 둘이 합쳐져 보여도 지적하지 않는다
- JSX 가 있으면 `.tsx`, 없으면 `.ts`. `node --test` 가 닿는 모듈은 `.ts` 이고 import 는 `@/` 로만(설계 §2-4)
- `any` 대신 `unknown` + 좁히기. 불가피하면 `// TODO(ts):` 를 붙인다
- 유틸이 번역 함수 `t` 를 받으면 `Translate`(`@/types/i18n`), 역할은 `Role`(`@/shared/utils/authTokens`)
- 목록 행은 `ResourceItem`(`@/types/resource`), 로그인 사용자는 `User`(`@/shared/context/UserContext`). window 이벤트·`postMessage` 신호 이름은 `@/shared/constants/events`
