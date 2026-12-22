import { createTheme } from '@mui/material/styles';
import type { BreakpointsOptions } from '@mui/material/styles';

const breakpoints: BreakpointsOptions = {
    // MUI 타입은 xl 을 필수로 요구하지만 원래부터 xl 을 넣지 않았다(어디서도 쓰지 않는다).
    // 값을 새로 정하면 테마 동작이 바뀌므로 단언으로 기존 값을 그대로 둔다.
    values: {
        xs: 0,
        sm: 320,
        tablet: 768,
        md: 1025,
        midLg: 1300, // 정보 패널이 문서함 위로 덮어씌우는 경계
        lg: 1468,
    } as NonNullable<BreakpointsOptions['values']>,
};

const theme = createTheme({ breakpoints });

export default theme.breakpoints;
