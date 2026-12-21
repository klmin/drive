import type { Dayjs } from 'dayjs';
import type { ReactNode } from 'react';

/** StyledDatePicker.js 를 옮길 때까지 쓰는 임시 타입(설계 §2-1) — 날짜 하나를 고르는 MUI DatePicker 래퍼 */
type StyledDatePickerProps = {
    value: Dayjs | null;
    setValue: (value: Dayjs | null) => void;
    minDate?: Dayjs;
    maxDate?: Dayjs;
    fullWidth?: boolean;
    height?: number;
    borderRadius?: number;
    iconSize?: number;
    error?: boolean;
};

export default function StyledDatePicker(props: StyledDatePickerProps): ReactNode;
