import Box from '@mui/material/Box';
import { useEffect, useRef } from 'react';
import { useState } from 'react';
import { useTranslations } from 'use-intl';
import { Stack, Typography } from '@mui/material';
import palette from '@/shared/theme/palette';
import PageHead from '@/shared/components/PageHead';
import DocumentAi from '@/features/admin/components/DocumentAi/DocumentAi';

export default function AdminDocumentAi() {
    const t = useTranslations();

    const [loading, setLoading] = useState(true);
    const tableContainerRef = useRef<HTMLDivElement>(null);

    const hiddenOverflow = () => {
        const container = document.querySelector<HTMLElement>('#container');
        const generalContainer = document.querySelector<HTMLElement>('#general-container');
        if (!container || !generalContainer) return;

        if (generalContainer.scrollHeight > container.clientHeight) {
            container.style.overflowY = 'scroll';
        } else {
            container.scrollTo(0, 0);
            container.style.overflowY = 'hidden';
        }
    };

    useEffect(() => {
        hiddenOverflow();
        window.addEventListener('resize', hiddenOverflow);

        return () => {
            window.removeEventListener('resize', hiddenOverflow);
        };
    }, [loading]);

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
                ref={tableContainerRef}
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
                        gap={1}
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
                            {t('AdminSidebar.DocumentAi')}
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
                    <DocumentAi loading={loading} setLoading={setLoading} />
                </Box>
            </Box>
        </>
    );
}
