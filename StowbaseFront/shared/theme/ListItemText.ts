import type { Components, Theme } from '@mui/material/styles';
import palette from '@/shared/theme/palette';
import typography from '@/shared/theme/typography';

const ListItemText: Components<Theme>['MuiListItemText'] = {
    styleOverrides: {
        primary: {
            color: palette.text_80,
            ...typography.body5,
        },
    },
};

export default ListItemText;
