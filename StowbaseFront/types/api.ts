// API 타입 — docs/openapi 에서 생성한 types/api.gen.ts 위의 얇은 도우미(docs/design/typescript-migration.md §3).
// 생성 파일은 손대지 않는다: 백엔드 컨트롤러·DTO → `./gradlew openapiExport` → `npm run api:types`.
// 화면 코드는 Schemas['XxxResponse'] 처럼 스키마 이름으로 쓰고, 경로 문자열(Ok<'/api/…', 'get'>)은 features/*/apis 안에만 둔다.
import type { components, paths } from './api.gen';

export type { components, paths };

/** 백엔드 DTO 스키마 — Schemas['ResourceListResponse'] */
export type Schemas = components['schemas'];

/** 경로에 실제로 있는 HTTP 메서드(생성 타입에서 없는 메서드는 `?: never`, parameters 는 메서드가 아니다) */
export type Method<P extends keyof paths> = {
    [M in keyof paths[P]]-?: paths[P][M] extends { responses: unknown } ? M : never;
}[keyof paths[P]];

type Json<T> = T extends { content: { 'application/json': infer B } } ? B : never;
type Success<R> = R extends { 200: infer X } ? X : R extends { 201: infer X } ? X : never;

/** 경로·메서드의 성공(200/201) 응답 본문 — ApiResponse 봉투({ result, code, message, data, … }) 전체. 본문이 없으면 never */
export type Ok<P extends keyof paths, M extends Method<P>> = paths[P][M] extends {
    responses: infer R;
}
    ? Json<Success<R>>
    : never;

/** 경로·메서드의 JSON 요청 본문. 본문이 없는 메서드(GET 등 `requestBody?: never`)·multipart 전용은 never */
export type Body<P extends keyof paths, M extends Method<P>> = paths[P][M] extends {
    requestBody?: infer RB;
}
    ? Json<NonNullable<RB>>
    : never;
