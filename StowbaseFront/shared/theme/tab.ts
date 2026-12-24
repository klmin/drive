import type { Components, Theme } from '@mui/material/styles';

const tab: Components<Theme>['MuiTab'] = {
    styleOverrides: {
        root: {
            color: 'black',
            fontWeight: 500,

            '&.Mui-disabled': {
                color: '#3a3d4999',
            },

            '&.Mui-selected': {
                color: 'black',
            },

            '&:hover': {
                color: 'black',
            },

            '&:focus': {
                color: 'black',
            },
        },
    },
};

export const tabs: Components<Theme>['MuiTabs'] = {
    styleOverrides: {
        indicator: {
            backgroundColor: 'black',
        },
    },
};

export default tab;
