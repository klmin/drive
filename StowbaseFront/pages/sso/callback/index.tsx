import { useSnackbarContext } from '@/shared/provider/SnackbarProvider';
import api from '@/shared/utils/api';
import {
    saveAuth,
    saveMfaSetup,
    saveMfaVerify,
    saveSsoLoginError,
    takeLoginRedirect,
    getOAuth2LoginPending,
    removeOAuth2LoginPending,
} from '@/shared/utils/authTokens';
import { useRouter } from '@/shared/hooks/useRouter';
import { useEffect } from 'react';
import { useTranslations } from 'use-intl';
import { ROUTES } from '@/shared/constants/routes';
import { withRedirect } from '@/shared/utils/safeRedirect';
import { body, isApiError } from '@/shared/utils/apiResponse';
import type { Schemas } from '@/types/api';

export default function SsoCallback() {
    const router = useRouter();
    const t = useTranslations();
    const { showSnackbar } = useSnackbarContext();

    // /sso/callback
    useEffect(() => {
        // 실패하면 돌아갈 곳을 다시 주소에 실어 재시도해도 이어지게 한다
        const backToLogin = (route: string) =>
            router.replace(withRedirect(route, takeLoginRedirect()));

        const run = async () => {
            try {
                const res = body(
                    await api.Get<Schemas['ApiResponseSsoSessionResponse']>(`auth/sso/session`)
                );
                // 응답 없음(네트워크 오류 등)은 세션 무효로 본다
                if (res == null) {
                    backToLogin(ROUTES.LOGIN_SSO_SESSION_INVALID);
                    return;
                }

                const data = isApiError(res) ? undefined : res.data;
                const login = data && 'userLanguage' in data ? data : null;
                const mfa = data && 'token' in data ? data : null;
                const token = mfa?.token ?? '';
                const challengeType =
                    mfa && 'challengeType' in mfa && typeof mfa.challengeType === 'string'
                        ? mfa.challengeType
                        : '';

                switch (data?.status) {
                    case 'login':
                        saveAuth('USER', login);
                        const redirect = takeLoginRedirect();
                        // MCP OAuth 연동 중 시작된 SSO 로그인 — 홈 대신 oauth2-login으로
                        // 복귀해 브리지(JWT→AS 세션 교환)를 이어간다 (MCP_OAUTH_BRIDGE_FLOW.md)
                        if (getOAuth2LoginPending()) {
                            removeOAuth2LoginPending();
                            router.replace(ROUTES.OAUTH2_LOGIN);
                            break;
                        }
                        const dlp = login?.defaultLandingPage;
                        router.push(redirect || (dlp === 'my-drive' ? ROUTES.DRIVE : `/${dlp}`));
                        break;
                    case 'mfa_setup':
                        saveMfaSetup(token);
                        router.replace(ROUTES.MFA_SETUP);
                        break;

                    case 'mfa_verify':
                        saveMfaVerify(token, challengeType);
                        router.replace(ROUTES.MFA_VERIFY);
                        break;

                    case 'error': {
                        const errorCode = data && 'errorCode' in data ? data.errorCode : null;
                        console.error('sso Login 실패 - error', errorCode);
                        saveSsoLoginError(errorCode);
                        backToLogin(ROUTES.LOGIN);
                        break;
                    }

                    default:
                        console.error('sso Login 실패 - UNKNOWN');
                        showSnackbar(t('loginToast.fail'), 'error');
                        backToLogin(ROUTES.LOGIN);
                }
            } catch (e) {
                console.error(e);
                backToLogin(ROUTES.LOGIN_SSO_SESSION_INVALID);
            }
        };

        run();
    }, []);

    return null;
}
