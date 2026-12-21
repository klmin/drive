import type { ReactNode } from 'react';

/** px(숫자) 또는 CSS 값(문자열) */
type Length = number | string;

/** LicenseWatermark.js 를 옮길 때까지 쓰는 임시 타입(설계 §2-1) */
declare const LicenseWatermark: (props: {
    /** md 이상 배치 */
    offset?: { right: Length; bottom: Length; left?: Length };
    /** md 미만 배치 — left 는 축소 시 남길 왼쪽 여백 */
    mobileOffset?: { right: Length; bottom: Length; left?: Length };
    zIndex?: number;
}) => ReactNode;
export default LicenseWatermark;
