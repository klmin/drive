import type { Components, Theme } from '@mui/material/styles';
import palette from '@/shared/theme/palette';
import typography from '@/shared/theme/typography';
import breakpoints from '@/shared/theme/breakpoints';

const menuItem: Components<Theme>['MuiMenuItem'] = {
    styleOverrides: {
        root: {
            [breakpoints.up('md')]: {
                minHeight: 36,
            },
            [breakpoints.down('md')]: {
                minHeight: 40,
            },
            color: palette.text_80,
            ...typography.body5,
            '&:hover': {
                backgroundColor: palette.btn_white_bg_hover,
            },
            '&.Mui-disabled': {
                opacity: 0.6,
            },
            '&.Mui-selected': {
                background: `${palette.btn_white_bg_selected} !important`, //
                '&:hover': {
                    backgroundColor: palette.btn_white_bg_hover,
                },
            },
        },
    },
};

export default menuItem;
