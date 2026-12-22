import type { Components, Theme } from '@mui/material/styles';

const dialog: Components<Theme>['MuiDialog'] = {
    styleOverrides: {
        // root: {
        //     padding: '0 8px'
        // },
        container: {
            padding: '0 8px',
        },
    },
};

export default dialog;
