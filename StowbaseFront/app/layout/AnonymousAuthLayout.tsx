import { useEffect, useLayoutEffect, useRef, useState } from 'react';
import type { ReactNode } from 'react';
import { AppBar, Box, Stack, Toolbar, Typography } from '@mui/material';
import { styled } from '@mui/material/styles';
import Image from '@/shared/components/Image';
import { useRouter } from '@/shared/hooks/useRouter';
import { useTranslations } from 'use-intl';
import palette from '@/shared/theme/palette';
import api from '@/shared/utils/api';
import useNavigate from '@/shared/hooks/useNavigate';
import { clearAuth } from '@/shared/utils/authTokens';
import useLoginConfig from '@/features/identity/hooks/useLoginConfig';
import { ROUTES } from '@/shared/constants/routes';
import LicenseWatermark from '@/shared/components/LicenseWatermark';

// const Main = styled('main')(({ theme }) => ({
//     flexGrow: 1,
//     backgroundColor: '#FAFAFA',
//     minHeight: '100vh',
// }));
const Main = styled('main')(() => ({
    flexGrow: 1,
    backgroundColor: '#FAFAFA',
    minHeight: 0,
}));

const MyAppBar = styled(AppBar)(({ theme }) => ({
    zIndex: theme.zIndex.drawer + 1,
    backgroundColor: '#fff',
    color: '#000',
    boxShadow: 'none',
    borderBottom: '1px solid #e0e0e0',
}));

export type AnonymousAuthLayoutProps = {
    children?: ReactNode;
    /** 참이면 본문을 그리지 않는다 */
    loading?: boolean;
};

const AnonymousAuthLayout = ({ children, loading }: AnonymousAuthLayoutProps) => {
    const t = useTranslations();
    const router = useRouter();
    const navigate = useNavigate();

    const { isJwt: isJwtLogin, errorRedirectUrl } = useLoginConfig();

    // 메뉴 스크롤 위치 저장을 위한 상태
    const [menusScrollPosition] = useState(0);
    const menusScrollRef = useRef<HTMLDivElement>(null);

    const handleLogin = async () => {
        if (isJwtLogin) {
            clearAuth('ANONYMOUS');
            navigate(errorRedirectUrl || ROUTES.LOGIN);
        } else {
            clearAuth('ANONYMOUS');
            navigate(ROUTES.LOGIN);
        }
    };

    useLayoutEffect(() => {
        const savedScrollPosition = sessionStorage.getItem('menusScrollPosition');
        if (savedScrollPosition && menusScrollRef.current) {
            menusScrollRef.current.scrollTop = parseInt(savedScrollPosition);
        }
    }, [router.pathname]);

    useEffect(() => {
        const savedScrollPosition = sessionStorage.getItem('menusScrollPosition');
        if (savedScrollPosition && menusScrollRef.current) {
            const timer = setTimeout(() => {
                if (menusScrollRef.current) {
                    menusScrollRef.current.scrollTop = parseInt(savedScrollPosition);
                }
            }, 10);
            return () => clearTimeout(timer);
        }
    }, [router.pathname]);

    useEffect(() => {
        sessionStorage.setItem('menusScrollPosition', menusScrollPosition.toString());
    }, [menusScrollPosition]);

    return (
        <Box sx={{ display: 'flex' }}>
            <Box sx={{ width: '100%' }}>
                {/** 상단 헤더 */}
                <MyAppBar
                    position="fixed"
                    sx={{
                        left: 0,
                        width: '100%',
                        zIndex: theme => theme.zIndex.drawer + 1,
                        borderBottom: { xs: 'none', md: `1px solid ${palette.divider_8}` },
                    }}
                >
                    <Toolbar
                        sx={{
                            justifyContent: 'space-between',
                            alignItems: 'center',
                            display: 'flex',
                            paddingLeft: `48px !important`,
                            paddingRight: `48px !important`,
                            maxWidth: '100%',
                            height: { xs: 56, md: 64 },
                            minHeight: 0,
                            gap: 4,
                        }}
                    >
                        <Box sx={{ width: { md: 200 } }}>
                            <Image
                                src={api.getBasicLogoImage()}
                                alt={'logo'}
                                width={75}
                                height={20}
                            />
                        </Box>

                        <Box sx={{ display: 'flex', alignItems: 'center' }}>
                            <Stack
                                direction="row"
                                alignItems="center"
                                justifyContent="center"
                                onClick={() => handleLogin()}
                                gap={2}
                                sx={{
                                    cursor: 'pointer',
                                    boxShadow: '0 0 4px 0 #3a3d492e',
                                    padding: {
                                        xs: 1,
                                        md: '8px 14px 8px 14px',
                                    },
                                    borderRadius: '21px',
                                }}
                            >
                                <Typography
                                    sx={{ display: { xs: 'none', md: 'flex' } }}
                                    variant={'body8'}
                                    color={'text_100'}
                                >
                                    {t('common.action.login')}
                                </Typography>
                            </Stack>
                        </Box>
                    </Toolbar>
                </MyAppBar>

                <Main
                    sx={{
                        p: 0,
                        background: '#fff',
                        minHeight: 0,
                        flexGrow: 1,
                        pt: { xs: '56px', md: '64px' },
                        maxWidth: '100%',
                        display: 'flex',
                        flexDirection: 'column',
                    }}
                >
                    {loading ? null : children}
                </Main>
            </Box>
            <LicenseWatermark />
        </Box>
    );
};

export default AnonymousAuthLayout;
