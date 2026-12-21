import type { ReactNode } from 'react';

/** 공유 유형 아이콘의 종류 */
export type ShareIconType = 'restricted' | 'internal' | 'public';

/** ShareTypeIcon.js 를 옮길 때까지 쓰는 임시 타입(설계 §2-1) */
declare const ShareTypeIcon: (props: {
    type: ShareIconType;
    /** 바깥 박스 크기(px), 기본 32 */
    boxSize?: number;
    /** 바텀시트용 작은 아이콘 */
    isBottomSheet?: boolean;
}) => ReactNode;
export default ShareTypeIcon;
