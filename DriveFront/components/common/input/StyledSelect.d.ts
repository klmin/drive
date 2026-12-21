import type { TextFieldProps } from '@mui/material';
import type { ForwardRefExoticComponent, RefAttributes } from 'react';

/**
 * StyledSelect.js 를 옮길 때까지 쓰는 임시 타입(설계 §2-1) — `select` TextField 에 너비·높이를 더한다.
 * ref 는 입력 요소(inputRef)를 가리킨다.
 */
type StyledSelectProps = TextFieldProps & {
    width?: number | string;
    height?: number | string;
};

declare const StyledSelect: ForwardRefExoticComponent<
    StyledSelectProps & RefAttributes<HTMLInputElement>
>;
export default StyledSelect;
