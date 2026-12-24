import { useEffect } from 'react';
import { useRouter } from '@/shared/hooks/useRouter';
import { Box, CircularProgress } from '@mui/material';
import api from '@/shared/utils/api';
import { saveAuth } from '@/shared/utils/authTokens';
import { ROUTES } from '@/shared/constants/routes';
import { body, isApiError } from '@/shared/utils/apiResponse';
import type { Schemas } from '@/types/api';

export default function AdminAuthEntry() {
    const router = useRouter();

    useEffect(() => {
        if (!router.isReady) return;

        const { key } = router.query;
        if (!key) {
            router.replace(ROUTES.ADMIN_LOGIN);
            return;
        }

        const verify = async () => {
            try {
                const res = body(
                    await api.Post<Schemas['ApiResponseLoginResponse']>(
                        'auth/admin/entry-key/verify',
                        { token: key }
                    )
                );
                if (!isApiError(res) && res?.code === 200) {
                    saveAuth('ADMIN', res.data);
                    router.replace(ROUTES.ADMIN_ACCOUNTS_USERS);
                } else {
                    router.replace(ROUTES.ADMIN_LOGIN);
                }
            } catch {
                router.replace(ROUTES.ADMIN_LOGIN);
            }
        };

        verify();
    }, [router.isReady, router.query]);

    return (
        <Box
            sx={{
                display: 'flex',
                justifyContent: 'center',
                alignItems: 'center',
                minHeight: '100vh',
            }}
        >
            <CircularProgress />
        </Box>
    );
}

AdminAuthEntry.noLayout = true;
