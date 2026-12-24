import type { Components, Theme } from '@mui/material/styles';
import palette from '@/shared/theme/palette';
import breakpoints from '@/shared/theme/breakpoints';

//list-button - 36px (AuthLayout New Drop Menu)
const menuListItemButton: Components<Theme>['MuiListItemButton'] = {
    styleOverrides: {
        root: {
            [breakpoints.up('md')]: {
                minHeight: 32,
            },
            [breakpoints.down('md')]: {
                minHeight: 40,
            },
            padding: '0 24px',
            '&:hover': {
                backgroundColor: palette.btn_white_bg_hover,
            },
        },
    },
};

export default menuListItemButton;
