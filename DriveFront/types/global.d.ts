/** lib.dom 에 아직 없는 브라우저 API */
interface NavigatorUAData {
    readonly platform: string;
}

interface Navigator {
    /** User-Agent Client Hints — Chromium 계열만 */
    readonly userAgentData?: NavigatorUAData;
}
