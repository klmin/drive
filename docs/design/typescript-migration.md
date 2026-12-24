# StowbaseFront TypeScript 전환

> 아래의 파일 경로는 폴더를 기능별(`features`·`shared`·`app`)로 옮기기 전 기준이다. 지금 구조는 `StowbaseFront/AGENTS.md` "폴더 구조".

## 0. 왜, 무엇을

StowbaseFront 는 JS(소스 300여 파일)에 React 19 · Next.js 15.5(Pages Router, `output: 'export'`) · MUI 7 · use-intl 4 다. 타입이 없어서 생기는 문제는 두 가지다.

| 문제 | 예 | TS 로 |
|---|---|---|
| API 계약이 코드에 없다 | 백엔드가 응답 필드 이름을 바꿔도 화면이 런타임에 `undefined` 로 깨진다. `docs/openapi` 와 화면 코드가 따로 논다 | OpenAPI 에서 타입을 생성해 **빌드가 깨진다** |
| 공용 함수·훅의 모양을 읽어야 안다 | `api.Get` 은 axios 응답을, `api.Post` 는 본문을 돌려주는 차이, 훅이 돌려주는 객체 키를 호출부마다 추측 | 시그니처가 문서가 된다. 에디터 자동완성 |

원칙
- **한 번에 갈아엎지 않는다.** `allowJs` 로 JS·TS 를 섞고, 파일 단위로 옮긴다. 기능 PR 과 전환 PR 을 섞지 않는다.
- **타입의 원천은 백엔드다.** API 타입은 손으로 쓰지 않고 `docs/openapi/*.json` 에서 생성한다(백엔드 → `docs/openapi` 일치는 `OpenApiExportTest` 가 이미 보장한다).
- **런타임 동작을 바꾸지 않는다.** 전환 PR 은 타입·확장자만 바꾼다. 버그를 발견하면 별도 PR.

### 범위 밖
- App Router 전환, 상태 관리 라이브러리 도입(TanStack Query 등), MUI 업그레이드 — 각각 따로 판단한다.
- 런타임 검증(zod 등). 우선 컴파일 타임만.

## 1. 단계

| 단계 | 내용 | 끝났다는 기준 | 크기 |
|---|---|---|---|
| 0 | 도구·검사 준비: tsconfig, typecheck(CI·pre-push), ESLint 가드 확장, **테스트 하네스의 `.ts` 대응**(§2-4) | JS 그대로 lint·test·build 통과 + 새 체크아웃에서 `npm run typecheck` 통과 | PR 1~2 |
| 1 | API 타입 생성 + drift 검사(§3) | 생성 코드 커밋, `docs/openapi` 만 바뀐 PR 에서도 검사가 돈다 | PR 1 |
| 1b | 백엔드 DTO nullability 정리(§3-3) | record DTO 전체의 `required`·`nullable` 표기 | PR 1 + `@NonNull` 좁히기는 수시로 |
| 2 | 기반 코드: `constants` → `utils/api` → `apis/*` → `utils/*` → `hooks/*` → `context`·`provider` | 이 폴더에 `.js` 없음. `apis/*` 반환 타입이 생성 타입 | PR 3~5 |
| 3 | 화면: `components/*` → `pages/*` (기능 묶음 단위) | `.js`/`.jsx` 0 (설정 파일 제외) | PR 8~12 |
| 4 | strict: `strict: true`, `noUncheckedIndexedAccess`, `allowJs: false` | typecheck strict 통과, `any` 개수 CI 출력 | PR 2~3 |

순서 이유: 타입은 **아래(유틸·API)에서 위(화면)로** 흐른다. 기반 코드부터 옮기면 화면을 옮길 때 이미 타입이 따라온다.

## 2. 0단계 — 도구

### 2-1. tsconfig

```jsonc
{
  "compilerOptions": {
    "target": "ES2022",
    "lib": ["dom", "dom.iterable", "es2023"],
    "module": "esnext",
    "moduleResolution": "bundler",
    "jsx": "preserve",              // Next 가 변환
    "allowJs": true,
    "checkJs": false,               // JS 는 검사하지 않는다(소음). 옮긴 파일만 검사
    "strict": false,                // 4단계에서 켠다
    "strictNullChecks": true,       // 예외: 처음부터 — null 버그가 이 전환의 주된 이득
    "verbatimModuleSyntax": true,   // 타입 import 는 반드시 `import type` — Node 타입 제거가 런타임에 깨지지 않게(§2-4)
    "erasableSyntaxOnly": true,     // enum·namespace·파라미터 프로퍼티 금지 — Node 가 지울 수 없는 문법(TS 5.8+)
    "noEmit": true,
    "resolveJsonModule": true,
    "isolatedModules": true,        // Next(SWC)·Node 처럼 파일 단위로 변환하는 도구와 맞춘다
    "esModuleInterop": true,        // Next 가 첫 build 때 넣는 값을 미리 둔다
    "skipLibCheck": true,
    "incremental": true,
    "paths": { "@/*": ["./*"] }
  },
  "include": ["next-env.d.ts", ".next/types/**/*.ts", "**/*.ts", "**/*.tsx", "**/*.js", "**/*.jsx"],
  "exclude": ["node_modules", "out", ".next/cache", "public", "node"]
}
```

- `jsconfig.json` 은 지운다(tsconfig 가 대신한다). `@/*` 경로는 그대로.
- `typescript` 를 devDependency 로 **정확한 버전 고정**(5.8 이상 — `erasableSyntaxOnly`). 지금은 전이 의존으로만 들어와 있다.
- Next 가 첫 build/dev 때 tsconfig 에 빠진 값을 추가한다. 0단계에서 `isolatedModules`·`esModuleInterop` 을 미리 넣어 두어 build·dev 후에도 바뀌지 않는다.
- `next-env.d.ts` 는 `.gitignore` 에 있고 Next 가 만든다(커밋하지 않는다). 그래서 **새 체크아웃에서는 typecheck 전에 생성해야 한다**(§2-2).
- `strictNullChecks` 와 `checkJs: false` 를 같이 쓰면 JS 파일 자체는 검사하지 않지만, **TS 가 import 하는 JS 의 타입은 JS 에서 추론된다**(`useState(null)` → `null`, `const x = {}` → `{}`). 아래→위 순서를 지키고, 그래도 걸리는 JS export 는 옮길 때까지 JSDoc 이나 옆에 `.d.ts` 로 임시 타입을 준다(`as any` 로 막지 않는다).

### 2-2. 스크립트·CI·pre-push

```json
"typecheck": "next typegen && tsc --noEmit",
"api:types": "openapi-typescript ../docs/openapi/stowbase-api.json -o types/api.gen.ts && openapi-typescript ../docs/openapi/stowbase-public-api.json -o types/public-api.gen.ts"
```

- `next typegen`(15.5+)이 `next-env.d.ts`·`.next/types` 를 만든다. 이것 없이 `tsc` 만 돌리면 새 체크아웃(CI)에서 실패하고 로컬(`.next` 가 남아 있음)에서만 통과한다.
- CI `frontend` 잡: API 타입 drift(1단계) → `npm run lint` → `npm run typecheck` → 테스트 → `npm run build`.
- `next build` 는 타입 오류로도 실패한다(기본값). `ignoreBuildErrors` 는 쓰지 않는다.
- `.githooks/pre-push`: StowbaseFront 가 바뀌면 lint 와 함께 typecheck. 1단계부터 `docs/openapi` 변경도 프론트 검사를 켜고, API 타입 drift(§3-1)를 먼저 본다.

### 2-3. ESLint

- `typescript-eslint`(recommended) 추가. 타입 정보가 필요한 규칙은 4단계.
- **테넌트 경로 가드 블록을 TS 로 넓힌다.** 지금 `next/router`·`next/link` 직접 import 금지(`no-restricted-imports`)와 `window.location` 직접 이동 경고가 `files: ['**/*.{js,jsx}']` 로 한정돼 있고, 예외 목록도 `hooks/useRouter.js` 처럼 `.js` 경로다. 그대로 두면 `.tsx` 로 옮긴 화면에서 가드가 조용히 꺼져 PATH 테넌트 모드의 `/t/{slug}` 접두가 빠진 이동이 생긴다. glob 과 예외 경로를 `{js,jsx,ts,tsx}` 로 바꾼다.

### 2-4. 테스트 (`node --test`)

지금 `tests/scripts/*.test.*` 3개는 Node 내장 러너로 돈다. 그대로 두면 2단계에서 깨진다.

| 테스트 | 지금 방식 | `.ts` 로 옮기면 |
|---|---|---|
| `office-settings.test.cjs`, `web-office-ticket.test.cjs` | 소스(`utils/officeSettings.js`, `apis/webOfficeApi.js`)를 `readFileSync` → `export` 를 정규식으로 지움 → `vm` 실행 | 파일을 못 찾고, 찾아도 타입 문법에서 SyntaxError |
| `chunk-upload.test.mjs` | 로더 훅(`chunk-upload/hooks.mjs`)이 `@/x` → `x.js`, `.js` 만 module 로 | `.ts` 를 못 찾는다 |

0단계에서 할 것(2단계 첫 PR 의 선행 조건):
1. vm 기반 두 테스트를 일반 `import` 로 바꾼다(로더 훅으로 `@/` 해석).
2. 로더 훅(`tests/scripts/support/hooks.mjs`, 테스트 공용): `@/x` 를 `x.ts` → `x.js` → `x/index.*` 순으로 찾고, `.ts` 는 `format: 'module-typescript'`. `.tsx` 는 Node 가 타입을 지우지 못하므로 후보에 넣지 않는다. 가짜 모듈은 `register` 의 `data.mocks` 로 받는다.
3. **Node 버전 정렬.** Node 타입 제거는 22.6+ 에서 `--experimental-strip-types` 플래그가 필요하고 22.18+ 부터 기본으로 켜진다. CI·Gradle 배포 빌드는 22.12.0, 로컬은 그보다 높아서 **로컬은 통과하고 CI 만 실패**한다. CI·`build.gradle.kts` 의 Node 를 22.18+ 로 올리거나, `node --test` 를 부르는 곳(ci.yml, pre-push)에 플래그를 넣는다. → **Node 를 올린다**(플래그는 잊기 쉽다). 0단계에서 22.23.5 로 올리고 `StowbaseFront/.nvmrc`(CI 가 읽는다)·`package.json` `engines` 에 적었다. 로더는 타입 제거가 없는 Node 에서 이유를 말하고 실패한다.
4. 규칙: Node 타입 제거는 `.tsx` 를 지원하지 않고 tsconfig `paths` 도 모른다. **테스트가 닿는 모듈은 `.ts`(JSX 없음)이고, import 는 `@/` 로만**(상대 import 는 확장자 문제로 해석 실패). 타입 import 는 `import type`(`verbatimModuleSyntax` 가 강제).

테스트가 늘어 jsdom·컴포넌트 테스트가 필요해지면 Vitest 로 옮기는 것을 그때 판단한다.

## 3. 1단계 — API 타입 생성

> 끝남(2026-12-20). openapi-typescript 7.13.0, `types/api.ts`(`Schemas`·`Ok`·`Body`·`Method`), `types/api.typecheck.ts`(도우미가 생성 타입과 맞물리는지 컴파일 검사), CI·pre-push drift 검사와 경로 필터, 생성 파일 보호 훅. 알림 훅은 따로 두지 않고 기존 `remind-openapi.sh` 문구에 `npm run api:types` 를 더했다(`docs/openapi` 는 Bash 로 만들어져 Edit 훅이 걸리지 않으므로, 원인인 컨트롤러·DTO 수정 때 한 번에 알린다).

### 3-1. 생성·drift 검사

`openapi-typescript` 는 OpenAPI 3.1 을 런타임 코드 없이 `paths`·`components` 타입으로 만든다. **정확한 버전으로 고정**한다(버전마다 출력이 다르다).

```ts
// types/api.gen.ts (생성, 손대지 않음)
export interface paths {
  '/api/v1/assistant/conversations': {
    post: { requestBody: …; responses: { 200: { content: { 'application/json': components['schemas']['ApiResponseAssistantStartResponse'] } } } };
  };
}
```

- 생성 파일은 커밋한다(빌드에 백엔드가 필요 없게). `types/*.gen.ts` 는 eslint·prettier 제외.
- **drift 검사**: CI·pre-push 가 `npm run api:types` 후 `git status --porcelain -- 'types/*.gen.ts'` 가 비어 있는지 본다(`git diff` 는 새로 생긴 파일을 못 잡는다. 생성 파일로 좁혀 `types/` 의 손으로 쓴 초안은 보지 않는다).
- **CI 경로 필터**: frontend 잡과 pre-push 의 프론트 판정에 `docs/openapi/` 를 넣는다. 지금은 `docs/openapi` 변경이 backend 만 켜서, 컨트롤러 + `docs/openapi` 만 바꾼 PR 이 재생성 없이 통과하고 다음 프론트 PR 에서 터진다. 이것까지 해야 컨트롤러 → `docs/openapi` → 프론트 타입 → 화면이 한 PR 안에서 닫힌다.

### 3-2. `utils/api` 의 타입

지금 `utils/api` 는 메서드마다 돌려주는 모양이 다르다.

| 경우 | 반환 |
|---|---|
| `Get`·`Put`·`Delete`·`Patch`·`PostRaw`·`*Form` 성공 | axios 응답 객체(본문은 `.data`) |
| `Post` 성공 | 본문(`res.data`) |
| 실패(`handleAuthError`) | 오류 본문(`err.response.data`), `null`, 끝나지 않는 Promise(이동 중), `isCsv` 면 `err` |

그래서 `apis/assistantApi.js` 의 `body()` 가 둘을 맞췄다. 2단계 첫 PR 에서 다음을 정한다.
- 메서드별 반환 타입을 시그니처로 드러낸다: `Get<T>(): Promise<AxiosResponse<T> | ApiError | null>` 처럼 **성공·오류를 유니온으로**. 오류를 성공 타입으로 가장하지 않는다(OpenAPI 에는 오류 응답 스키마가 없다 — `ApiError` 는 손으로 정의: `{ result, code, message }`).
- `body()` 를 공용으로 옮기고 타입 가드(`isApiError`)를 같이 둔다.
- 반환 모양을 통일(전부 본문)할지는 **별도 PR**(동작 변경이다).

> 2단계 (A) 에서 반영. `utils/apiResponse.ts` 에 `ApiError`·`ApiFailure`(`ApiError | null | undefined` — 응답 없는 네트워크 오류는 `undefined`)·`isApiError`·`body()`. 메서드는 `Get<T>(): Promise<AxiosResponse<T> | ApiFailure>`, `Post<T>(): Promise<T | AxiosResponse<T> | ApiFailure>`, `PostForm` 은 `isCsv` 때문에 `| AxiosError`. 요청 config 의 `__roleType`·`__probe`·`_retry` 는 `types/axios.d.ts` 로 axios 타입을 넓힌다.
> 타입을 붙이며 드러난 기존 동작(통일 PR 에서 다룬다):
> - `Post` 는 401 → 재발급 → 재시도에 성공하면 본문이 아니라 axios 응답을 돌려준다. `res.code` 를 바로 보는 호출부는 그때 실패로 본다. `apis/*` 는 `body()` 로 맞췄다(`registerRecent`·오피스 URL 발급·`createDocument` 는 이 경우가 고쳐진다 — 문서 생성은 실패 토스트 뒤 다시 만들어 중복 문서가 생길 수 있었다). `body()` 는 axios 응답을 `res.data.code` 대신 응답 고유 키(status·headers·config)로 가른다(봉투 안 `data` 에 `code` 가 있는 본문을 잘못 꺼내지 않는다).
> - 실패 때 응답 본문을 가리지 않고 돌려주므로 `ApiError` 모양이 아닌 값(프록시 502 HTML, Spring 기본 오류, Blob)도 온다. `isApiError` 가 false 라도 성공으로 단정하지 않는다.
> - `PatchForm`·`PutForm` 은 토큰 자리 기본값이 없어 `undefined` 로 부르면 `getAuthConfig` 가 config(`__roleType`·헤더)를 버린다. 역할은 경로로 정해지고 multipart 헤더는 axios 가 FormData 로 붙여 지금은 증상이 없다.

```ts
// types/api.ts
import type { paths, components } from './api.gen';

export type Schemas = components['schemas'];
type Json<T> = T extends { content: { 'application/json': infer B } } ? B : never;
type Success<R> = R extends { 200: infer X } ? X : R extends { 201: infer X } ? X : never;

/** 경로에 실제로 있는 메서드 — 없는 메서드(`?: never`)·parameters 는 고를 수 없다 */
export type Method<P extends keyof paths> = {
  [M in keyof paths[P]]-?: paths[P][M] extends { responses: unknown } ? M : never;
}[keyof paths[P]];

/** 경로·메서드의 성공(200/201) 응답 본문 — { result, code, message, data } 전체 */
export type Ok<P extends keyof paths, M extends Method<P>> =
  paths[P][M] extends { responses: infer R } ? Json<Success<R>> : never;

/** JSON 요청 본문 — GET(`requestBody?: never`)·multipart 전용은 never(NonNullable 로 먼저 거른다) */
export type Body<P extends keyof paths, M extends Method<P>> =
  paths[P][M] extends { requestBody?: infer RB } ? Json<NonNullable<RB>> : never;
```

```ts
// apis/assistantApi.ts
export const startConversation = async (question: string, scope: Scope[] = []) =>
  body<Ok<'/api/v1/assistant/conversations', 'post'>>(await api.Post(BASE, { question, scope }));
```

- 화면 코드는 `Schemas['ResourceListResponse']` 처럼 **스키마 이름**으로 쓴다. 경로 문자열은 `apis/*` 안에만 둔다.
- `openapi-fetch` 로 클라이언트까지 바꾸는 안은 하지 않는다. 인터셉터(역할 헤더, 테넌트 접두, 401 처리)를 다시 짜야 해서 범위가 커진다.

### 3-3. nullability (1b)

1b 전에는 `stowbase-api.json` 의 스키마 300여 개 중 일부에만 `required` 가 있었고, `null` 을 표기한 속성은 없었다. 그래서 생성 타입은 거의 모든 필드가 `?:`(undefined)였고, 서버가 실제로 보내는 `null` 은 타입에 나타나지 않았다. 이것은 `strictNullChecks` 로 얻으려던 이득과 맞지 않는다.

**결정: 전역 규칙 + 예외.** DTO 를 하나씩 표기하지 않고 `common/config/RecordNullabilityCustomizer` 한 곳에서 표기한다. 프론트에서 타입을 덮어쓰지 않는다.
- 사실: Jackson 은 record 의 null 컴포넌트도 `"key": null` 로 쓴다(전역 inclusion 설정이 없다). 그래서 응답 record 의 필드는 "항상 오고, 값은 null 일 수 있다".
- nullable(`ModelConverter`): 아래에 해당하지 않는 record 컴포넌트는 모두 `type: [T, "null"]` 로 표기한다(`$ref` 는 `anyOf: [$ref, null]`, enum 은 허용 값에 null 을 더한다).
  - 예외: primitive, JSpecify `@NonNull`, `@NotNull`·`@NotBlank`·`@NotEmpty`
- required(`GlobalOpenApiCustomizer`): 응답에서만 쓰는 record 스키마는 컴포넌트를 모두 required 로 표기한다. 요청 본문·파라미터에서 닿는 스키마에는 표기하지 않는다. 빠진 키도 받기 때문이다(기존 `@Schema(requiredMode)`·`@NotNull` 표기는 그대로 둔다).
- 대상 밖:
  - `@JsonInclude(NON_NULL 등)` 이 붙은 record·컴포넌트(null 이면 키가 빠진다)
  - `@JsonIgnore` 컴포넌트
  - class DTO(Lombok)와 `ApiResponse` 봉투(NON_NULL)
- 이름 충돌: springdoc 은 단순 이름이 같은 record 를 한 스키마로 합친다. 어느 쪽이 남는지는 해석 순서에 달렸다. 모양이 다른 충돌이 있으면 한쪽 record 의 필드·required 가 다른 쪽 응답에 붙으므로 `@Schema(name = …)` 로 이름을 나눈다(1b 에서 5건). `OpenApiExportTest` 가 모양이 다른 충돌을 검사한다.
- 기본값을 nullable 로 둔 이유: 프론트가 null 처리를 빠뜨리면 타입 오류로 드러난다. 절대 null 이 아닌 필드는 런타임 보장을 확인한 뒤 `@NonNull` 로 좁힌다. 화면을 옮기다 걸리는 필드부터 좁힌다.
- 새 DTO 에는 따로 할 일이 없다. 생성 타입에서 `T | null` 은 `?.`·`??` 로 다루고, 값이 꼭 있어야 하는 곳은 `as` 대신 null 검사로 좁힌다.

## 4. 2단계 — 기반 코드

순서: `constants` → `utils/api` → `apis/*` → 나머지 `utils` → `hooks` → `context`·`provider`.

PR 은 셋으로 나눈다: (A) `constants`·`utils/api`·`apis/*` — 끝남(#179), (B) 나머지 `utils` — 끝남(#180), (C) `hooks`·`context`·`provider` — 진행 중.

(B) 에서 정한 것
- `Role` 은 `utils/authTokens` 에 둔다(`utils/api` 는 다시 내보낸다). sessionStorage 키는 `SESSION_KEY`(`as const`)로 모았다.
- 유틸이 받는 번역 함수는 `types/i18n.ts` 의 `Translate`. lib.dom 에 없는 브라우저 API(`navigator.userAgentData`)는 `types/global.d.ts`.
- `apis/*` 밖에서는 경로 문자열(`Ok<'/api/…'>`) 대신 `Schemas['ApiResponseXxx']` 로 응답 타입을 쓴다.
- 서버 값에 화면이 `null` 을 넣는 곳(어시스턴트 칩 지우기)은 `Nullable<Schemas[…]>` — 생성 타입이 null 을 모르기 때문(1b 에서 생성 타입이 null 을 표기해 `Partial<Schemas[…]>` 로 바꿨다).
- `scripts/test-tenant-quota.cjs`(소스를 `vm` 으로 읽던 남은 테스트)는 `tests/scripts/tenant-quota.test.mjs` 로 옮겼다.

(C) 에서 정한 것
- provider 는 JSX 가 있어 `.tsx`(`configLoader` 만 `.ts`), hooks·context 는 `.ts`.
- 컨텍스트는 `createContext<Value | null>(null)` 로 두고, 꺼내는 훅이 Provider 밖이면 던진다(예전에도 구조 분해에서 TypeError 로 멈추던 자리라 메시지만 분명해졌다). `useUser` 만 예외 — 공개 공유 페이지처럼 Provider 밖에서 null 을 읽는다.
- 목록·다이얼로그가 주고받는 리소스 행은 `types/resource.ts` 의 `ResourceItem`(목록마다 DTO 가 달라 공통 필드만 선택으로).
- window 이벤트·`postMessage` 신호 이름은 `constants/events.ts`(`APP_EVENT`·`WINDOW_MESSAGE`). 보내는 쪽 JS 화면은 3단계에서 바꾼다.
- 실패 값의 `errorCode` 는 `errorCodeOf()` 로 읽는다. `isApiError` 는 `result: false` 가 있어야 참이라, 봉투가 아닌 오류 본문(라이선스 `{ code, error }` 등)을 놓친다.
- `Post` 결과를 `code` 로 판정하던 곳(묶음 다운로드·붙여넣기·중요 표시)은 `body()` 로 감쌌다 — 재발급 후 재시도한 요청이 axios 응답으로 와서 실패로 보이던 것이 성공으로 처리된다(A 의 `createDocument` 와 같은 수정).

규칙
- 파일 하나 = `git mv` + 타입 추가. **이름 변경 커밋을 먼저** 두고 내용 변경은 다음 커밋(main 은 merge commit 으로 머지하므로 커밋이 그대로 남아 `git log --follow` 가 따라간다).
- JSX 가 있으면 `.tsx`, 없으면 `.ts`(hooks·context·provider 중 JSX 를 쓰는 파일 주의).
- `any` 대신 `unknown` + 좁히기. 정말 모르면 `// TODO(ts): …` 와 함께 `any` (4단계에서 센다).
- 훅은 반환 타입을 명시한다(추론에 맡기면 내부 변경이 호출부를 조용히 바꾼다).
- 이벤트 이름(`'api-response'` 등)·localStorage 키·라우트는 `as const` 객체로 모아 문자열 오타를 막는다.

## 5. 3단계 — 화면

- 기능 묶음 단위 PR(파일 목록·업로드·공유·휴지통·관리자 설정·어시스턴트 …). PR 하나에 20~30 파일.
- 컴포넌트 props 는 `type XxxProps = {…}` 로 파일 안에 둔다. `React.FC` 는 쓰지 않는다.
- MUI 테마 확장이 있으면 `theme/` 에 모듈 보강(`declare module '@mui/material/styles'`).
- use-intl(v4): 메시지 키를 타입으로 — `declare module 'use-intl' { interface AppConfig { Messages: typeof import('./messages/ko.json') } }`. 기준은 `ko.json`, en·es 키가 ko 와 같은지는 기존 메시지 검사(`add-message` 스킬)로 맞춘다. 없는 키가 컴파일 오류가 된다.
- 전환 PR 마다 확인: `npm run build`(정적 export), 해당 화면 스모크(또는 MSW 모드), 테스트.

순서: **자주 바뀌는 화면부터**(git 변경 횟수 기준). 1순위인 `components/common/dialog`(34파일, 약 15,000줄)는 stowbase·admin 화면이 쓰는 아래쪽 코드이기도 해서 먼저 옮기고, 셋으로 나눈다.
- (3-1) 파일 작업: 업로드·복사·이동·폴더 정리·버전·미리보기와 공용 Alert·GlobalDialog
- (3-2) 공유: FileShareDialog
- (3-3) 계정·관리: 사용자·비밀번호·API Key·IdP·테넌트·그룹
- 그다음은 관리자 화면(`components/views/admin`·`pages/admin`) → 드라이브 목록 화면 → 인증 화면

(3-1) 에서 정한 것
- MUI 테마 확장(typography variant·palette 색·breakpoint)은 `theme/mui.d.ts` 의 모듈 보강으로 둔다. 키는 테마 JS 에서 읽는다.
- 아직 JS 인 공용 컴포넌트(`StyledButton`·`StyledTextField`·`LicenseWatermark`)는 옆에 `.d.ts` 를 두고, 옮길 때 지운다. `skipLibCheck` 라 `.d.ts` 안의 오류는 typecheck 가 잡지 않는다. 실제 컴포넌트와 눈으로 맞춘다.
- `GlobalDialog` 의 종류 → 컴포넌트 맵은 `ComponentType<any>`(TODO(ts))로 둔다. 종류별 props 를 묶는 일은 dialog 를 다 옮긴 뒤에 한다.
- 폴더 선택 dialog(복사·이동·폴더 정리)가 같이 쓰는 행 타입은 `dialog/folderPicker.ts` 에 둔다.

## 6. 4단계 — strict

- `strict: true` 를 켜고 나오는 오류를 폴더 단위 PR 로 고친다.
- `noUncheckedIndexedAccess`: 배열·맵 인덱스 접근을 `T | undefined` 로. 켤지는 0단계 직후 오류 양을 재 보고 정한다.
- `allowJs: false` 로 JS 유입을 막는다(설정 파일 `*.config.mjs`·`tests/scripts` 의 `.mjs` 는 제외).
- CI 에 `any` 개수 출력, 늘어나면 리뷰에서 지적.

## 7. 하네스·리뷰 반영

| 대상 | 바꿀 것 |
|---|---|
| `AGENTS.md` | 프로젝트 맥락에 "StowbaseFront: TypeScript(전환 중, allowJs)", 명령에 `typecheck`·`api:types`, 생성 타입 손대지 않기, 테스트가 닿는 모듈 규칙(§2-4) |
| `.claude/hooks/guard-files.sh`·`guard-bash.sh` | `StowbaseFront/types/*.gen.ts` 보호(`guard-bash` 는 `PROTECTED_TREES`·판정 함수) + **`test-hooks.sh` 사례 추가** |
| ~~`.claude/hooks/remind-api-types.sh`(새로)~~ | 1단계에서 기존 `remind-openapi.sh` 문구에 합쳤다(§3 머리말) |
| `.githooks/pre-push` | StowbaseFront 또는 `docs/openapi` 변경 시 typecheck·drift |
| CI `frontend` | 경로 필터에 `docs/openapi/`, typecheck, drift, Node 22.18+ |
| `.claude/skills/add-message` | use-intl 타입 기준(ko.json) |
| 리뷰 가이드 | 프론트 항목에 "`any`·`as` 단언으로 생성 타입을 우회하는지", "`next/router`·`next/link` 직접 사용" 추가 |

## 8. 위험

| 위험 | 대응 |
|---|---|
| 전환 중 기능 PR 과 충돌 | 기능 묶음 단위로 짧게, 이름 변경 커밋 분리, 한 번에 한 묶음만 |
| 프론트 타입 오류 = **화면 이미지 생성 실패** | `stage-web.sh` 가 `npm run build` 를 돌린다. frontend 잡의 typecheck·build 를 필수 체크(`ci-passed`)로 두어 main 에 타입 오류가 들어가지 않게 한다 |
| 생성 타입의 nullability 부족 | §3-3. 프론트에서 덮어쓰지 않고 백엔드 어노테이션을 고친다 |
| 로컬·CI 환경 차이(Node 버전, `.next` 잔존) | `typecheck` 에 `next typegen`, Node 버전 정렬. 0단계 PR 은 새 클론에서 확인 |
| 테넌트 경로 가드가 TS 에서 꺼짐 | §2-3 ESLint glob 확장 |
| 정적 export·use-intl과 TS 설정 충돌 | 0단계 PR 에서 build·dev·MSW 모드를 다 돌려 본다 |

## 9. 정할 것
- `noUncheckedIndexedAccess` 를 켤지(0단계 직후 오류 양 측정).
- `utils/api` 반환 모양 통일(전부 본문)을 할지 — 하면 별도 동작 변경 PR.
