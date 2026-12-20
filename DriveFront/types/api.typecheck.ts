// types/api.ts 도우미가 생성 타입과 맞물리는지 컴파일 때 확인한다(`npm run typecheck`) — 런타임 코드 없음.
// openapi-typescript 를 올려 생성 모양이 바뀌면 여기서 먼저 깨진다.
import type { Body, Method, Ok, Schemas } from './api';

type Equal<A, B> =
    (<T>() => T extends A ? 1 : 2) extends <T>() => T extends B ? 1 : 2 ? true : false;
type Expect<T extends true> = T;

export type Checks = [
    // 200 응답 본문 = 봉투 스키마, data = DTO
    Expect<
        Equal<
            Ok<'/api/v1/assistant/conversations', 'post'>,
            Schemas['ApiResponseAssistantStartResponse']
        >
    >,
    Expect<
        Equal<
            NonNullable<Ok<'/api/v1/assistant/conversations', 'post'>['data']>,
            Schemas['AssistantStartResponse']
        >
    >,
    // 요청 본문
    Expect<
        Equal<Body<'/api/v1/assistant/conversations', 'post'>, Schemas['ConversationStartRequest']>
    >,
    // 본문 없는 GET·multipart 전용 요청은 never — unknown 이면 아무 값이나 본문으로 넘어간다
    Expect<Equal<Body<'/api/v1/assistant/conversations', 'get'>, never>>,
    Expect<Equal<Body<'/api/v1/admins/branding', 'put'>, never>>,
    // 없는 메서드는 고를 수 없다
    Expect<Equal<Method<'/api/v1/assistant/conversations'>, 'get' | 'post'>>,
    // 본문 없는 200(리다이렉트)은 never
    Expect<Equal<Ok<'/api/v1/auth/sso/callback/oidc', 'get'>, never>>,
];
