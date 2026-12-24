import { useEffect } from 'react';
import api from '@/shared/utils/api';
import { useRouter } from '@/shared/hooks/useRouter';
import {
    keepLoginRedirect,
    saveAuth,
    saveMfaSetup,
    saveMfaVerify,
    setLoginSuccessSession,
    takeLoginRedirect,
} from '@/shared/utils/authTokens';
import { ROUTES } from '@/shared/constants/routes';
import { safeExternalUrl } from '@/shared/utils/safeRedirect';
import { isAxiosError } from 'axios';
import { body, isApiError } from '@/shared/utils/apiResponse';
import type { ApiError } from '@/shared/utils/apiResponse';
import type { Schemas } from '@/types/api';

type LoginConfig = Schemas['LoginConfigResponse'];
/** JWT 로그인 실패 본문 — 428(MFA 필요)이면 data 에 MFA 진행 정보가 온다 */
type JwtLoginError = ApiError & { data?: Schemas['Mfa'] | null };

export default function JwtLogin() {
    const router = useRouter();

    // useLoginConfig 훅을 쓰지 않는 이유:
    // 이 페이지는 마운트 즉시 login-config 조회 → JWT 인증을 순차 실행해야 하므로
    // loginConfig가 null인 채로 인증이 실행될 수 있음
    const getLoginSettingInfo = async (): Promise<LoginConfig | null> => {
        const res = body(
            await api.Get<Schemas['ApiResponseLoginConfigResponse']>('auth/login-config', {})
        );
        if (!isApiError(res) && res?.code === 200) return res.data ?? null;
        return null;
    };

    const authenticateWithJwt = async (settingInfo: LoginConfig | null) => {
        // login/error 가 따르는 것과 같은 기준(http·https)으로 거른 오류 이동 URL
        const errorRedirectUrl = safeExternalUrl(settingInfo?.errorRedirectUrl);
        try {
            const res = body(
                await api.Post<Schemas['ApiResponseSsoJwtLoginResponse']>('auth/sso/jwt', {
                    token: router.query?.t,
                })
            );
            if (!isApiError(res) && res?.code === 200) {
                const data = res.data;
                const redirect = takeLoginRedirect();
                // 로그인 필요 없음 - 이미 로그인 된 상태 (접속하려는 토큰 정보의 유저 = 드라이브에 로그인된 유저)
                if (data && 'status' in data && data.status === 'already_logged_in') {
                    router.replace(redirect || ROUTES.HOME);
                } else {
                    // jwt로 로그인
                    // 쿠키 저장
                    const login = data && 'userLanguage' in data ? data : null;
                    saveAuth('USER', login);

                    setLoginSuccessSession(login?.userLanguage);

                    const dlp = login?.defaultLandingPage;
                    router.replace(redirect || (dlp === 'my-drive' ? ROUTES.DRIVE : `/${dlp}`));
                }
            }
        } catch (err) {
            const failure = isAxiosError<JwtLoginError>(err) ? err.response?.data : undefined;
            const code = failure?.code; // 428이면 mfa인증 필요
            const errorCode = failure?.errorCode;

            const data = failure?.data;
            const mfaChallengeType = data?.mfaChallengeType;
            const token = data?.token ?? '';
            console.error(err);
            // MFA 활성화된 유저 -> OTP 인증 필요
            if (code === 428 && mfaChallengeType) {
                keepLoginRedirect();
                switch (mfaChallengeType) {
                    case 'setup':
                        saveMfaSetup(token);
                        router.replace(ROUTES.MFA_SETUP);
                        break;

                    case 'verify':
                        saveMfaVerify(token, data?.challengeType ?? '');
                        router.replace(ROUTES.MFA_VERIFY);
                        break;
                    default:
                        console.error('jwt Login 실패 - 428');
                        if (settingInfo?.loginType === 'jwt' && errorRedirectUrl) {
                            sessionStorage.setItem('loginErrorRedirectUrl', errorRedirectUrl);
                            router.replace(ROUTES.LOGIN_ERROR);
                        }
                }
            } else {
                // ex) SSO_018 - jwt 유저와 기존 드라이브 로그인 유저 불일치
                console.error('jwt Login 실패 - ' + errorCode);
                if (errorRedirectUrl) {
                    sessionStorage.setItem('loginErrorRedirectUrl', errorRedirectUrl);
                    router.replace(ROUTES.LOGIN_ERROR);
                } else {
                    router.replace(ROUTES.ERROR_PAGE);
                }
            }
        }
    };

    useEffect(() => {
        if (!router.isReady) return;
        const init = async () => {
            const settingInfo = await getLoginSettingInfo();
            await authenticateWithJwt(settingInfo);
        };
        init();
    }, [router.isReady]);

    return null;
}
