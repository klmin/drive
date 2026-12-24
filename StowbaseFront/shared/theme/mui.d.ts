/**
 * MUI 테마 확장의 타입 — shared/theme/index.ts 가 넣는 값(커스텀 typography variant, palette 색, breakpoint)을 컴포넌트 props 가 받게 한다.
 * 키는 각 테마 파일에서 그대로 읽으므로 값을 추가하면 타입도 따라온다.
 */
/* eslint-disable @typescript-eslint/no-empty-object-type -- 모듈 보강은 키 목록을 extends 로만 더할 수 있다 */
import type { PaletteColor, PaletteColorOptions } from '@mui/material/styles';
import type palette from './palette';
import type typography from './typography';

type CustomColor = keyof typeof palette;
type CustomVariant = Exclude<keyof typeof typography, 'fontFamily' | 'color'>;
type Flags<K extends string> = { [P in K]: true };

declare module '@mui/material/styles' {
    interface Palette extends Record<CustomColor, PaletteColor> {}
    interface PaletteOptions extends Partial<Record<CustomColor, PaletteColorOptions>> {}
    interface BreakpointOverrides {
        tablet: true;
        midLg: true;
    }
}

declare module '@mui/material/Typography' {
    interface TypographyPropsVariantOverrides extends Flags<CustomVariant> {}
}

declare module '@mui/material/Button' {
    interface ButtonPropsColorOverrides extends Flags<CustomColor> {}
    /** 테마에 스타일은 없지만 여러 화면이 쓰는 크기 값 — MUI 기본 크기 패딩을 받지 않는다 */
    interface ButtonPropsSizeOverrides {
        mdall: true;
    }
}
