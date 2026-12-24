/** lib.dom 에 아직 없는 브라우저 API */
interface NavigatorUAData {
    readonly platform: string;
}

interface Navigator {
    /** User-Agent Client Hints — Chromium 계열만 */
    readonly userAgentData?: NavigatorUAData;
}

interface Window {
    /** 조립한 API 주소(`shared/provider/configLoader`) — 디버깅용으로 전역에 둔다 */
    __APP_CONFIG__?: import('@/shared/provider/configLoader').AppConfig;
}
