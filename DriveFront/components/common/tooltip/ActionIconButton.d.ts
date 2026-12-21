import type { MouseEventHandler, ReactNode } from 'react';
import type { SxProps, Theme } from '@mui/material';

/** ActionIconButton.js 를 옮길 때까지 쓰는 임시 타입(설계 §2-1) */

/** 툴팁 달린 20px 아이콘 버튼 — alt 가 없으면 title 을 쓴다 */
declare const ActionIconButton: (props: {
    title: ReactNode;
    icon: string;
    alt?: string;
    onClick?: MouseEventHandler<HTMLButtonElement>;
    disabled?: boolean;
    sx?: SxProps<Theme>;
}) => ReactNode;

export default ActionIconButton;
