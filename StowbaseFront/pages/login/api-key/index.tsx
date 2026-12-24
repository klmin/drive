import { useEffect, useRef, useState } from 'react';
import api from '@/shared/utils/api';
import { useRouter } from '@/shared/hooks/useRouter';
import { applyApiPrefix } from '@/shared/provider/configLoader';
import { clearAuth, setLanguage } from '@/shared/utils/authTokens';
import {
    clearApiKeySession,
    setApiKeySession,
    waitForApiKeyMessage,
} from '@/shared/utils/apiKeySession';
import { getLicenseBlockStatus } from '@/shared/utils/license';
import type { LicenseBlockStatus, LicenseStatusResponse } from '@/shared/utils/license';
import ApiKeyEntryStatus from '@/features/identity/components/ApiKeyEntryStatus';
import type { ApiKeyEntryFailure } from '@/features/identity/components/ApiKeyEntryStatus';
import { ROUTES } from '@/shared/constants/routes';
import { safeRedirectPath } from '@/shared/utils/safeRedirect';
import { isAxiosResponse } from '@/shared/utils/apiResponse';
import type { Schemas } from '@/types/api';
import PageHead from '@/shared/components/PageHead';

// 진입 차단 안내 i18n 키 (사용자 로그인 화면과 동일)
const LICENSE_BLOCK_MESSAGE: Partial<Record<LicenseBlockStatus, ApiKeyEntryFailure>> = {
    NOT_ISSUED: {
        titleKey: 'licenseDialog.unregistered.title',
        descKey: 'licenseDialog.unregistered.message',
    },
    // 응답 없음 — 등록 여부를 확인할 수 없으므로 미등록으로 안내
    NO_RESPONSE: {
        titleKey: 'licenseDialog.unregistered.title',
        descKey: 'licenseDialog.unregistered.message',
    },
};

// 그 밖의 차단 상태(만료·시트 초과·인증 실패)
const LICENSE_BLOCKED_MESSAGE: ApiKeyEntryFailure = {
    titleKey: 'common.label.licenseExpired',
    descKey: 'licenseDialog.expired.message',
};

const AUTH_FAILURE: ApiKeyEntryFailure = {
    titleKey: 'common.errorPage.authFail.title',
    descKey: 'common.errorPage.authFail.desc',
};

/** developers iframe 진입 — 부모 창이 보낸 사용자 API Key 로 진입 */
export default function ApiKeyLogin() {
    const router = useRouter();
    const startedRef = useRef(false);
    const [failure, setFailure] = useState<ApiKeyEntryFailure | null>(null);

    useEffect(() => {
        if (!router.isReady || startedRef.current) return;
        startedRef.current = true;

        const fail = (message: ApiKeyEntryFailure) => {
            clearAuth('USER');
            setFailure(message);
        };

        const enter = async () => {
            clearApiKeySession();
            const message = await waitForApiKeyMessage();
            if (!message) return fail(AUTH_FAILURE);

            if (message.prefix) applyApiPrefix(message.prefix);
            setApiKeySession('USER', message.apiKey, message.prefix);

            const userRes = await api.Get<Schemas['ApiResponseUserResponse']>('users', {}, null, {
                __roleType: 'USER',
            });
            const user = isAxiosResponse(userRes) ? userRes.data?.data : undefined;
            if (!user) return fail(AUTH_FAILURE);

            const result =
                await api.Get<NonNullable<LicenseStatusResponse>['data']>('config/license-status');
            const blockStatus = getLicenseBlockStatus(result);
            if (blockStatus) {
                return fail(LICENSE_BLOCK_MESSAGE[blockStatus] || LICENSE_BLOCKED_MESSAGE);
            }

            if (user.userLanguage) setLanguage('USER', user.userLanguage);
            sessionStorage.removeItem('treeExpandedState');

            const redirect = safeRedirectPath(router.query.redirect);
            const dlp = user.defaultLandingPage;
            const defaultRoute = dlp
                ? dlp === 'my-drive'
                    ? ROUTES.DRIVE
                    : `/${dlp}`
                : ROUTES.HOME;
            router.replace(redirect || defaultRoute);
        };

        enter();
    }, [router.isReady]);

    return (
        <>
            <PageHead section="common" />
            <ApiKeyEntryStatus failure={failure} />
        </>
    );
}
