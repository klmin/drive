import type { NamedExoticComponent } from 'react';

/** Menus.js 를 옮길 때까지 쓰는 임시 타입(설계 §2-1) — 사용자 화면 왼쪽 메뉴. 공유 메뉴는 shareEnabled === true 일 때만 보인다 */
declare const Menus: NamedExoticComponent<{ shareEnabled?: boolean | null }>;
export default Menus;
