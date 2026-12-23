import PageHead from '@/components/common/PageHead';
import { Box } from '@mui/material';
import SuperAdminApiKeys from '@/components/views/super-admin/accounts/api-keys/SuperAdminApiKeys';
import palette from '@/theme/palette';

export default function ApiKeysPage() {
    return (
        <>
            <PageHead section="superAdmin" />
            <Box
                sx={{
                    height: '100vh',
                    backgroundColor: palette.white,
                    overflow: 'hidden',
                    display: 'flex',
                    flexDirection: 'column',
                }}
            >
                <Box
                    sx={{
                        flex: 1,
                        minHeight: 0,
                        display: 'flex',
                        flexDirection: 'column',
                        alignItems: 'flex-start',
                        position: 'relative',
                        backgroundColor: 'inherit',
                        pt: 8,
                        pb: 40,
                        px: {
                            md: 12,
                            xs: 4,
                        },
                        gap: 8,
                    }}
                >
                    <SuperAdminApiKeys />
                </Box>
            </Box>
        </>
    );
}
