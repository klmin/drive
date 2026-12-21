import type { ReactNode } from 'react';

/** RoleCheckboxGroup.js 를 옮길 때까지 쓰는 임시 타입(설계 §2-1) */

/** 계정에 부여할 수 있는 역할 — 화면 표시 순서 */
export declare const ASSIGNABLE_ROLES: string[];

/**
 * 역할 선택(USER·ADMIN 체크박스).
 * lockedRoles: 해제할 수 없는 역할 → 안내 문구. lockedMessage: 있으면 역할 전체를 잠근다.
 */
declare const RoleCheckboxGroup: (props: {
    roles: string[];
    onChange: (roles: string[]) => void;
    lockedRoles?: Record<string, string | null | undefined>;
    lockedMessage?: string | null;
}) => ReactNode;
export default RoleCheckboxGroup;
