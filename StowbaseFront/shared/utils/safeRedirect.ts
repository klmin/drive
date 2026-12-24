// 로그인 전후 이동 대상 검증 — 요청·설정값을 그대로 location 에 넣지 않도록 허용할 모양만 통과시킨다.
// 판정은 브라우저와 같은 WHATWG URL 파서에 맡긴다: 탭·개행 제거, `\` → `/` 처리 뒤의 실제 이동 대상을 본다.

import { detectTenantPrefix } from '@/shared/utils/tenantPrefix';

const SAME_ORIGIN_BASE = 'http://same.invalid';

/** `?redirect=` 값이 같은 출처의 앱 내부 경로(`/...`)면 그대로, 아니면 '' (`//evil`, `/\evil` 등 거부). */
export function safeRedirectPath(value: unknown): string {
    if (typeof value !== 'string' || !value.startsWith('/')) return '';
    try {
        const { origin, pathname } = new URL(value, SAME_ORIGIN_BASE);
        // 정규화하거나 테넌트 접두를 떼면 `//evil` 이 되는 값(`/.//evil`, `/t/acme//evil`)도 거부한다
        const path = pathname.slice(detectTenantPrefix(pathname).length);
        return origin === SAME_ORIGIN_BASE && !path.startsWith('//') ? value : '';
    } catch {
        return '';
    }
}

/** 로그인 뒤 돌아갈 경로를 `?redirect=` 로 붙인 로그인 화면 주소 — 돌아갈 곳이 없으면 그대로 */
export function withRedirect(loginRoute: string, redirect: string): string {
    if (!redirect) return loginRoute;
    return `${loginRoute}${loginRoute.includes('?') ? '&' : '?'}redirect=${encodeURIComponent(redirect)}`;
}

// 서버 JwtConfigRequest.errorRedirectUrl 의 @Pattern 과 같은 규칙 — 설정 폼이 서버가 거부할 값을 미리 막는다
const HTTP_URL = /^https?:\/\/\S+$/i;

/** 관리자가 설정한 외부 이동 URL 이 http·https 절대 URL 이면 앞뒤 공백을 뗀 값, 아니면 '' (`javascript:`·`data:`·상대경로·중간 공백 거부). */
export function safeExternalUrl(value: unknown): string {
    // 앞뒤 공백은 브라우저도 떼고 이동하므로 판정 전에 뗀다(폼도 뗀 값을 저장한다)
    const url = typeof value === 'string' ? value.trim() : '';
    if (!HTTP_URL.test(url)) return '';
    try {
        const { protocol } = new URL(url);
        return protocol === 'http:' || protocol === 'https:' ? url : '';
    } catch {
        return '';
    }
}
