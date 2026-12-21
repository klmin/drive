import type { HTMLAttributes, ReactNode } from 'react';

/** ContextSubMenu.js 를 옮길 때까지 쓰는 임시 타입(설계 §2-1) — 하위 메뉴 자리(지금은 시험용 항목만 그린다) */
export default function ContextSubMenu(
    props: HTMLAttributes<HTMLUListElement> & {
        menuState: { visible: boolean; top: number; left: number; selectedRow?: unknown };
        onClose: () => void;
        checkItems?: unknown[];
    }
): ReactNode;
