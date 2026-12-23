import type { Components, Theme } from '@mui/material/styles';

const divider: Components<Theme>['MuiDivider'] = {
    styleOverrides: {
        root: {
            // height: '1px',
            // backgroundColor: palette.divider_12,
        },
    },
};

export default divider;
