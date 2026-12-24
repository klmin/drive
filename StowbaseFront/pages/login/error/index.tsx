import { useEffect, useState } from 'react';
import { useRouter } from '@/shared/hooks/useRouter';
import { Box, Stack, Typography } from '@mui/material';
import PageHead from '@/shared/components/PageHead';
import Image from '@/shared/components/Image';
import palette from '@/shared/theme/palette';
import { useTranslations } from 'use-intl';
import useLoginConfig from '@/features/identity/hooks/useLoginConfig';
import { ROUTES } from '@/shared/constants/routes';
import { takeLoginRedirect } from '@/shared/utils/authTokens';
import { safeExternalUrl, withRedirect } from '@/shared/utils/safeRedirect';

export default function LoginError() {
    const t = useTranslations();
    const router = useRouter();
    const { errorRedirectUrl: configRedirectUrl, refetchLoginConfig } = useLoginConfig();
    const [count, setCount] = useState(5);
    const [storedRedirectUrl, setStoredRedirectUrl] = useState('');

    useEffect(() => {
        const url = sessionStorage.getItem('loginErrorRedirectUrl') || '';
        setStoredRedirectUrl(url);
    }, []);

    // sessionStorage는 새로고침 직후 등 loginConfig 로딩 전 사용할 임시값이고,
    // loginConfig가 로드되면 항상 그 값을 우선한다 (sessionStorage 유실/불일치 시 /login <-> /login/error 무한 루프 방지)
    // 설정값은 useLoginConfig 가 이미 거른 값, sessionStorage 값만 여기서 거른다(javascript: 등은 '값 없음'과 같게 로그인으로)
    const errorRedirectUrl = configRedirectUrl || safeExternalUrl(storedRedirectUrl);

    useEffect(() => {
        if (count <= 0) {
            sessionStorage.removeItem('loginErrorRedirectUrl');
            if (errorRedirectUrl) {
                // eslint-disable-next-line no-restricted-syntax -- 테넌트에 설정된 외부 리다이렉트 URL
                window.location.href = errorRedirectUrl;
            } else {
                refetchLoginConfig();
                router.replace(withRedirect(ROUTES.LOGIN, takeLoginRedirect()));
            }
            return;
        }
        const timer = setTimeout(() => setCount(prev => prev - 1), 1000);
        return () => clearTimeout(timer);
    }, [count, errorRedirectUrl]);

    return (
        <>
            <PageHead section="loginError" />
            <Box
                sx={{
                    width: '100%',
                    height: '100vh',
                    display: 'flex',
                    flexDirection: 'column',
                    justifyContent: 'center',
                    alignItems: 'center',
                    pb: '80px',
                    '@media (max-width: 360px)': {
                        pb: 0,
                        px: '16px',
                        py: '211px',
                    },
                    bgcolor: palette.white,
                    overflow: 'hidden',
                }}
            >
                <Stack
                    alignItems="center"
                    gap="16px"
                    sx={{
                        width: 360,
                        px: '12px',
                        '@media (max-width: 360px)': {
                            width: '100%',
                        },
                    }}
                >
                    {/* 일러스트 */}
                    <Box sx={{ width: 120, height: 120, position: 'relative' }}>
                        <Image
                            src="/login/img-login-error.png"
                            alt="login error"
                            fill
                            style={{ objectFit: 'contain' }}
                            priority
                        />
                    </Box>

                    <Stack alignItems="center" gap="52px">
                        {/* 텍스트 */}
                        <Stack alignItems="center" gap="16px" sx={{ alignSelf: 'stretch' }}>
                            <Typography
                                sx={{
                                    width: 360,
                                    fontSize: 20,
                                    fontWeight: 600,
                                    lineHeight: '30px',
                                    color: palette.text_100,
                                    textAlign: 'center',
                                    '@media (max-width: 360px)': {
                                        width: '100%',
                                    },
                                }}
                            >
                                {t('user.login.errorPage.title')}
                            </Typography>
                            <Typography
                                sx={{
                                    width: 336,
                                    fontSize: 15,
                                    fontWeight: 400,
                                    lineHeight: '22px',
                                    color: palette.text_80,
                                    textAlign: 'center',
                                    '@media (max-width: 360px)': {
                                        width: '100%',
                                    },
                                    whiteSpace: 'pre-line',
                                }}
                            >
                                {t('user.login.errorPage.body')}
                            </Typography>
                        </Stack>

                        {/* 카운트다운 */}
                        <Stack direction="row" alignItems="center" gap="8px">
                            <Box sx={{ width: 20, height: 20, position: 'relative' }}>
                                <Image
                                    src="/login/icon-ic-login-error-timer.svg"
                                    alt="timer"
                                    fill
                                    style={{ objectFit: 'contain' }}
                                />
                            </Box>
                            <Typography
                                sx={{
                                    fontSize: 14,
                                    fontWeight: 600,
                                    lineHeight: '20px',
                                    color: palette.text_40,
                                    textAlign: 'center',
                                }}
                            >
                                {t('user.login.errorPage.bodyAfter', { count })}
                            </Typography>
                        </Stack>
                    </Stack>
                </Stack>
            </Box>
        </>
    );
}
