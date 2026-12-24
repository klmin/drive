import { useEffect } from 'react';
import { useSnackbarContext } from '@/shared/provider/SnackbarProvider';

export default function LoginSuccessToast() {
    const { showSnackbar } = useSnackbarContext();

    useEffect(() => {
        const flag = sessionStorage.getItem('loginSuccess');
        const msg = sessionStorage.getItem('loginSuccessMessage');

        if (flag && msg) {
            showSnackbar(msg, 'success');
            sessionStorage.removeItem('loginSuccess');
            sessionStorage.removeItem('loginSuccessMessage');
        }
    }, []);

    return null;
}
