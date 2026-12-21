import type { ButtonProps } from '@mui/material';
import type { ForwardRefExoticComponent, RefAttributes } from 'react';

/** StyledButton.js 를 옮길 때까지 쓰는 임시 타입(설계 §2-1) — MUI Button props 를 그대로 받는다 */
declare const StyledButton: ForwardRefExoticComponent<
    ButtonProps & RefAttributes<HTMLButtonElement>
>;
export default StyledButton;
