import StyledTextField from '@/shared/components/input/StyledTextField';
import { Container, Box, Typography } from '@mui/material';
import { useEffect, useState } from 'react';
import type { KeyboardEvent } from 'react';
import { isAxiosError } from 'axios';
import StyledButton from '@/shared/components/button/StyledButton';
import palette from '@/shared/theme/palette';
import PageHead from '@/shared/components/PageHead';
import { useTranslations } from 'use-intl';
import typography from '@/shared/theme/typography';
import { useRouter } from '@/shared/hooks/useRouter';
import { useSnackbarContext } from '@/shared/provider/SnackbarProvider';
import api from '@/shared/utils/api';
import {
    getMfaVerify,
    removeMfaVerify,
    saveAuth,
    setLoginSuccessSession,
    takeLoginRedirect,
    getOAuth2LoginPending,
    removeOAuth2LoginPending,
} from '@/shared/utils/authTokens';
import useLoginConfig from '@/features/identity/hooks/useLoginConfig';
import { ROUTES } from '@/shared/constants/routes';
import { body, errorCodeOf, isApiError } from '@/shared/utils/apiResponse';
import type { Schemas } from '@/types/api';

/** MFA 검증 실패 본문 — Spring 기본 오류 본문의 HTTP status 로 분기한다 */
type MfaErrorBody = { status?: number };

export default function Verify() {
    const [otpCode, setOtpCode] = useState('');
    const t = useTranslations();
    const { showSnackbar } = useSnackbarContext();
    const router = useRouter();
    const { token, type } = getMfaVerify();
    const { loginConfig, isJwt: isJwtLogin, errorRedirectUrl } = useLoginConfig();

    // otpCode 검증
    const handleVerify = async () => {
        if (type === 'totp') {
            try {
                const res = await api.Post<Schemas['ApiResponseLoginResponse']>('auth/mfa/verify', {
                    t: token,
                    c: otpCode,
                });
                // 요청 수 제한(429) — api 공통 처리가 에러를 throw 하지 않고 본문을 돌려준다
                if (errorCodeOf(res) === 'REQUEST_013') {
                    showSnackbar(t('mfaVerify.tooManyRequests'), 'error');
                    return;
                }
                const verifyBody = body(res);
                if (verifyBody && !isApiError(verifyBody) && verifyBody.code === 200) {
                    const loginData = verifyBody.data;
                    // 쿠키 저장
                    saveAuth('USER', loginData);

                    removeMfaVerify();

                    setLoginSuccessSession(loginData?.userLanguage);
                    const redirect = takeLoginRedirect();

                    // MCP OAuth 연동 중 시작된 MFA — 홈 대신 oauth2-login으로 복귀해
                    // 브리지(JWT→AS 세션 교환)를 이어간다 (MCP_OAUTH_BRIDGE_FLOW.md)
                    if (getOAuth2LoginPending()) {
                        removeOAuth2LoginPending();
                        router.replace(ROUTES.OAUTH2_LOGIN);
                        return;
                    }

                    // OTP 검증 성공
                    router.push(
                        redirect ||
                            (loginData?.defaultLandingPage === 'my-drive'
                                ? ROUTES.DRIVE
                                : ROUTES.HOME)
                    );
                }
            } catch (err) {
                console.error(err);
                const status = isAxiosError<MfaErrorBody>(err)
                    ? err.response?.data?.status
                    : undefined;

                if (status === 400) {
                    // OTP 검증 실패 (잘못된 코드)
                    showSnackbar(t('mfaVerify.invalidCode'), 'error');
                } else if (status === 401) {
                    // OTP 검증 실패 (만료된 ct)
                    showSnackbar(t('mfaVerify.expiredChallenge'), 'error');
                } else {
                    showSnackbar(t('mfaVerify.expiredChallenge'), 'error');
                }
            }
        }
    };

    const handleKeyDown = async (e: KeyboardEvent) => {
        if (e.key === 'Enter') {
            e.preventDefault();
            await handleVerify();
        }
    };

    useEffect(() => {
        if (!token && loginConfig !== null) {
            removeMfaVerify();
            router.replace((isJwtLogin && errorRedirectUrl) || ROUTES.LOGIN);
        }
    }, [loginConfig]);

    if (!token) return null;

    return (
        <>
            <PageHead section="common" />

            <Container
                maxWidth={false}
                sx={{
                    display: 'flex',
                    flexDirection: 'column',
                    justifyContent: 'center',
                    alignItems: 'center',
                    minHeight: '100vh',
                    pb: '80px',
                }}
            >
                <Box
                    sx={{
                        width: 400,
                        pt: '32px',
                        pb: '24px',
                        px: '32px',
                        backgroundColor: palette.white,
                        borderRadius: '16px',
                        display: 'flex',
                        flexDirection: 'column',
                        gap: '24px',
                    }}
                >
                    {/* 타이틀 + 설명 + 입력 영역 */}
                    <Box sx={{ display: 'flex', flexDirection: 'column', gap: '16px' }}>
                        {/* 타이틀 */}
                        <Typography
                            sx={{
                                textAlign: 'center',
                                color: palette.text_100,
                                ...typography.h4,
                            }}
                        >
                            {t('user.login.mfa.title')}
                        </Typography>

                        {/* 설명 */}
                        <Typography
                            sx={{
                                textAlign: 'center',
                                color: palette.text_80,
                                ...typography.body5,
                            }}
                        >
                            {t('mfaVerify.description')}
                        </Typography>

                        {/* 입력 필드 */}
                        <StyledTextField
                            type="text"
                            value={otpCode}
                            onChange={e => setOtpCode(e.target.value)}
                            placeholder={t('mfaVerify.placeholder')}
                            variant="outlined"
                            fullWidth
                            height={40}
                            onKeyDown={handleKeyDown}
                            InputProps={{
                                sx: {
                                    '&.MuiInputBase-root.MuiInputBase-sizeSmall': {
                                        borderRadius: '4px',
                                        backgroundColor: `${palette.white} !important`,
                                        color: palette.text_100,
                                        ...typography.body3,
                                    },
                                },
                            }}
                        />
                    </Box>

                    {/* 로그인 버튼 */}
                    <StyledButton
                        color="btn_point_bg"
                        sx={{ width: '100%', height: 40, borderRadius: '4px' }}
                        onClick={handleVerify}
                        disabled={!otpCode}
                    >
                        <Typography
                            sx={{
                                ...typography.body5,
                                color: !otpCode ? palette.text_40 : palette.white,
                            }}
                        >
                            {t('common.action.login')}
                        </Typography>
                    </StyledButton>
                </Box>
            </Container>
        </>
    );
}
