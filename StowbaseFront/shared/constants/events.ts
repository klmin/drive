/** window 이벤트 — `shared/utils/api` 가 응답마다 발행해 공유 상태(클라이언트 설정 등)를 다시 읽게 한다 */
export const APP_EVENT = {
    API_RESPONSE: 'api-response',
} as const;

/** `window.postMessage` 로 같은 창에 보내는 새로고침 신호(`useWindowMessage` 가 받는다) */
export const WINDOW_MESSAGE = {
    STOWBASE_RELOAD: 'stowbase_reload',
    QUOTA_RELOAD: 'quota_reload',
} as const;

export type WindowMessage = (typeof WINDOW_MESSAGE)[keyof typeof WINDOW_MESSAGE];
