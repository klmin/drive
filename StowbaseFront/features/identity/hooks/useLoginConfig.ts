import {
    useLoginConfigContext,
    type LoginConfig,
} from '@/features/identity/provider/LoginConfigProvider';
import { safeExternalUrl } from '@/shared/utils/safeRedirect';

export type LoginConfigState = {
    loginConfig: LoginConfig | null | undefined;
    isLocal: boolean;
    isOidc: boolean;
    isJwt: boolean;
    errorRedirectUrl: string | undefined;
    passwordResetEnabled: boolean;
    refetchLoginConfig: () => void;
};

export default function useLoginConfig(): LoginConfigState {
    const { loginConfig, refetchLoginConfig } = useLoginConfigContext();
    return {
        loginConfig,
        isLocal: loginConfig?.loginType === 'local',
        isOidc: loginConfig?.loginType === 'oidc',
        isJwt: loginConfig?.loginType === 'jwt',
        // 관리자 설정값을 여기서 한 번 거른다 — 모든 소비처가 http·https 절대 URL 만 받는다
        errorRedirectUrl: safeExternalUrl(loginConfig?.errorRedirectUrl) || undefined,
        // SYSTEM_MANAGED 는 재설정 메일 발송이 막혀 있다(TENANT_011) — 값이 없으면 허용으로 본다
        passwordResetEnabled: loginConfig?.passwordResetEnabled !== false,
        refetchLoginConfig,
    };
}
