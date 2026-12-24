import PageHead from '@/shared/components/PageHead';
import { Box } from '@mui/material';
import SuperAdminTenants from '@/features/super-admin/components/accounts/tenants/Tenants';
import palette from '@/shared/theme/palette';

export default function Tenants() {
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
                    <SuperAdminTenants />
                </Box>
            </Box>
        </>
    );
}
