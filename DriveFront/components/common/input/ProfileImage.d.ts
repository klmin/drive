import type { ReactNode } from 'react';

/** ProfileImage.js 를 옮길 때까지 쓰는 임시 타입(설계 §2-1) — src 가 없거나 못 읽으면 기본 이미지를 쓴다 */
declare const ProfileImage: (props: {
    src?: string | null;
    alt?: string;
    /** px, 기본 24 (fill 이면 무시) */
    width?: number;
    height?: number;
    /** 부모 크기를 채운다 */
    fill?: boolean;
    priority?: boolean;
}) => ReactNode;
export default ProfileImage;
