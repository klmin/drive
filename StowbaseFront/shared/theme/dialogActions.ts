import type { Components, Theme } from '@mui/material/styles';
import breakpoints from '@/shared/theme/breakpoints';

const dialogActions: Components<Theme>['MuiDialogActions'] = {
    styleOverrides: {
        root: {
            gap: '6px',
            padding: 0,
            marginTop: '24px',

            [breakpoints.up('tablet')]: {
                flexDirection: 'row',
            },
            [breakpoints.down('tablet')]: {
                flexDirection: 'column',
            },

            '& > :not(:first-of-type)': {
                marginLeft: '0px !important',
            },
        },
    },
};

export default dialogActions;
