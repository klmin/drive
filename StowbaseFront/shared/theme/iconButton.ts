import type { Components, Theme } from '@mui/material/styles';
import palette from '@/shared/theme/palette';

const iconButton: Components<Theme>['MuiIconButton'] = {
    styleOverrides: {
        root: {
            '&:hover': {
                backgroundColor: palette.btn_white_bg_hover,
            },
            '&:focus': {
                backgroundColor: palette.btn_white_bg_selected,
            },
            '&:disabled': {
                opacity: 0.32,
            },
        },
    },
};

export default iconButton;
