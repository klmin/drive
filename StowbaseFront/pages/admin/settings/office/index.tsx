import Box from '@mui/material/Box';
import { useState } from 'react';
import { useTranslations } from 'use-intl';
import Office from '@/features/admin/components/setting/Office';
import { Stack, Typography } from '@mui/material';
import palette from '@/shared/theme/palette';
import PageHead from '@/shared/components/PageHead';

export default function AdminOffice() {
    const t = useTranslations();

    // Office 가 첫 조회를 마치면 끈다(이 화면은 값을 읽지 않는다)
    const [, setLoading] = useState(true);
    return (
        <>
            <PageHead section="admin" />
            <Box
                sx={{
                    height: '100vh',
                    backgroundColor: 'white',
                    overflowY: 'auto',
                    pb: 16,
                }}
                id={'container'}
            >
                <Box
                    sx={{
                        width: 'var(--admin-main-w)',
                        position: 'fixed',
                        background: 'white',
                        zIndex: 999,
                        px: {
                            md: 12,
                            xs: 4,
                        },
                        pt: {
                            xs: 7,
                            md: 5,
                        },
                    }}
                >
                    <Stack
                        direction={'row'}
                        alignItems={'flex-end'}
                        gap={6}
                        sx={{
                            position: 'relative',
                            '&:after': {
                                content: '""',
                                position: 'absolute',
                                bottom: 0,
                                left: 0,
                                width: '100%',
                                height: '1px',
                                backgroundColor: palette.divider_8,
                            },
                        }}
                    >
                        <Typography noWrap variant={'h4_h5'} color={'text_100'}>
                            {t('AdminSidebar.Office')}
                        </Typography>
                    </Stack>
                </Box>
                <Box
                    sx={{
                        display: 'flex',
                        flexDirection: 'column',
                        minHeight: '100vh',
                        alignItems: 'center',
                        position: 'relative',
                        backgroundColor: 'inherit',
                        pb: 16,
                        px: {
                            md: 12,
                            xs: 4,
                        },
                    }}
                >
                    <Office setLoading={setLoading} />
                </Box>
            </Box>
        </>
    );
}
