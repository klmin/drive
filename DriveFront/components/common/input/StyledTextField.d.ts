import type { TextFieldProps } from '@mui/material';
import type { ForwardRefExoticComponent, ReactNode, RefAttributes } from 'react';

/**
 * StyledTextField.js 를 옮길 때까지 쓰는 임시 타입(설계 §2-1) — MUI TextField props 에 너비·높이·오류 문구를 더한다.
 * ref 는 입력 요소(inputRef)를 가리킨다.
 */
type StyledTextFieldProps = TextFieldProps & {
    width?: number | string;
    height?: number | string;
    /** 입력 아래에 보이는 오류 문구 */
    errorMessage?: ReactNode;
};

declare const StyledTextField: ForwardRefExoticComponent<
    StyledTextFieldProps & RefAttributes<HTMLInputElement>
>;
export default StyledTextField;

export declare function FieldErrorMessage(props: { message?: ReactNode }): ReactNode;
