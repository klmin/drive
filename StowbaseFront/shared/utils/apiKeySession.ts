import type { Role } from '@/shared/utils/authTokens';
import { getTenantPrefix } from '@/shared/utils/tenantPrefix';

/**
 * developers iframe 진입 시 부모 창이 넘긴 API Key·API 주소 prefix.
 * 화면 전체 이동·새로고침에도 남도록 sessionStorage 에 둔다(탭을 닫으면 사라짐). 쿠키에는 저장하지 않는다.
 * 저장할 때의 테넌트 경로와 다른 테넌트에서는 쓰지 않는다.
 */
const STORAGE_KEY = 'stowbaseApiKeySession';

/** Stowbase → 부모 창: 메시지 받을 준비 완료 */
const READY_MESSAGE = 'stowbase:ready';
/** 부모 창 → Stowbase: `{ type, apiKey, prefix }` */
const API_KEY_MESSAGE = 'stowbase:api-key';
const WAIT_TIMEOUT_MS = 10000;

/** 인텔릭트 팝업 → Stowbase: API Key 요청 */
const INTELLECT_READY_MESSAGE = 'intellect:ready';
/** Stowbase → 인텔릭트 팝업: `{ type, apiKey, prefix }` */
const INTELLECT_API_KEY_MESSAGE = 'intellect:api-key';

/** API Key 세션 — 저장할 때의 테넌트 접두(tenantPrefix)와 같은 경로에서만 쓴다 */
export type ApiKeySession = {
    role: Role;
    apiKey: string;
    prefix: string;
    tenantPrefix: string;
};

/** 부모 창이 보낸 API Key */
export type ApiKeyMessage = { apiKey: string; prefix: string };

let cached: ApiKeySession | null | undefined;

function read(): ApiKeySession | null {
    if (cached !== undefined) return cached;
    try {
        // 저장값이 없으면 JSON.parse(null) → null
        cached = JSON.parse(sessionStorage.getItem(STORAGE_KEY) as string) || null;
    } catch {
        cached = null;
    }
    return cached ?? null;
}

/** 진입 화면(USER/ADMIN)에서 받은 API Key 로 세션 시작 */
export function setApiKeySession(role: Role, apiKey: string, prefix: string): void {
    cached = { role, apiKey, prefix, tenantPrefix: getTenantPrefix() };
    try {
        sessionStorage.setItem(STORAGE_KEY, JSON.stringify(cached));
    } catch {
        // 저장소를 못 쓰면 이 화면에서만 유지
    }
}

/** 현재 테넌트의 API Key 세션 — 없으면 null */
export function getApiKeySession(): ApiKeySession | null {
    const session = read();
    return session && session.tenantPrefix === getTenantPrefix() ? session : null;
}

export function clearApiKeySession(): void {
    cached = null;
    try {
        sessionStorage.removeItem(STORAGE_KEY);
    } catch {
        // 무시
    }
}

/** API Key 세션인지 (role 생략 시 역할 무관) */
export function hasApiKeySession(role?: Role | null): boolean {
    const session = getApiKeySession();
    return !!session && (!role || session.role === role);
}

/** iframe 안에서 열렸는지 — Stowbase 를 띄울 수 있는 부모는 서버의 frame-ancestors 가 developers 로 제한한다 */
export function isEmbedded(): boolean {
    return typeof window !== 'undefined' && window.parent !== window;
}

/**
 * 부모 창에 준비 완료를 알리고 API Key 메시지를 기다린다.
 * 부모 창이 보낸 메시지만 받는다. 시간 안에 안 오면 null.
 */
export function waitForApiKeyMessage(): Promise<ApiKeyMessage | null> {
    return new Promise(resolve => {
        if (!isEmbedded()) {
            resolve(null);
            return;
        }

        const onMessage = (event: MessageEvent) => {
            if (event.source !== window.parent) return;
            const { type, apiKey, prefix } = event.data || {};
            if (type !== API_KEY_MESSAGE || typeof apiKey !== 'string' || !apiKey) return;
            cleanup();
            resolve({ apiKey, prefix: typeof prefix === 'string' ? prefix : '' });
        };
        const cleanup = () => {
            clearTimeout(timer);
            window.removeEventListener('message', onMessage);
        };

        window.addEventListener('message', onMessage);
        // 메시지·만료는 이 함수가 끝난 뒤에 오므로 cleanup 이 timer 를 읽을 때는 이미 정해져 있다
        const timer = setTimeout(() => {
            cleanup();
            resolve(null);
        }, WAIT_TIMEOUT_MS);

        // 비밀 정보가 없고 부모는 frame-ancestors 로 제한되므로 targetOrigin 은 '*'
        window.parent.postMessage({ type: READY_MESSAGE }, '*');
    });
}

/** developers iframe 안의 사용자 화면인지 — 문서를 팝업으로 열고 인텔릭트에 `em=1` 을 붙인다 */
export function isDevelopersEmbed(): boolean {
    return isEmbedded() && hasApiKeySession('USER');
}

/**
 * 이 창이 연 인텔릭트 팝업의 `intellect:ready` 에 보관 중인 API Key·prefix 로 응답한다.
 * 같은 origin 이고 opener 가 이 창인 팝업에만 응답한다. 해제 함수를 반환.
 */
export function listenIntellectApiKeyRequest(): () => void {
    const onMessage = (event: MessageEvent) => {
        if (event.origin !== window.location.origin) return;
        if (event.data?.type !== INTELLECT_READY_MESSAGE) return;

        const popup = event.source;
        // 팝업 창만 — MessagePort·ServiceWorker 는 opener 가 없다
        if (!popup || !('opener' in popup) || popup.opener !== window) return;

        const session = getApiKeySession();
        if (!session || session.role !== 'USER') return;

        // 키가 담기므로 targetOrigin 은 Stowbase origin 으로 지정
        popup.postMessage(
            { type: INTELLECT_API_KEY_MESSAGE, apiKey: session.apiKey, prefix: session.prefix },
            window.location.origin
        );
    };

    window.addEventListener('message', onMessage);
    return () => window.removeEventListener('message', onMessage);
}
