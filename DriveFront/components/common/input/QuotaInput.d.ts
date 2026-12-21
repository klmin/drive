import type { ReactNode } from 'react';
import type { SxProps, Theme } from '@mui/material';

/** QuotaInput.js 를 옮길 때까지 쓰는 임시 타입(설계 §2-1) */

/** ↑/↓ 증감 값 — 바꿀 값이 없으면 null */
export declare const stepQuotaValue: (
    value: string | number | null | undefined,
    direction: number
) => string | null;

/** 용량 입력칸 + 단위(GB/MB) 선택 — onChange 는 입력 이벤트 대신 `{ target: { name, value } }` 를 넘긴다 */
declare const QuotaInput: (props: {
    name: string;
    value: string;
    unit: string;
    onChange: (e: { target: { name: string; value: string } }) => void;
    onUnitChange: (unit: string) => void;
    error?: boolean;
    errorMessage?: string;
    placeholder?: string;
    sx?: SxProps<Theme>;
}) => ReactNode;
export default QuotaInput;
