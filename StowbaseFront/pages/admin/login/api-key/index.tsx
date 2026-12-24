import { useEffect, useRef, useState } from 'react';
import { useTranslations } from 'use-intl';
import api from '@/shared/utils/api';
import { useRouter } from '@/shared/hooks/useRouter';
import { useDialog } from '@/shared/provider/DialogProvider';
import { applyApiPrefix } from '@/shared/provider/configLoader';
import { clearAuth, setLanguage, removePasswordChangeRequired } from '@/shared/utils/authTokens';
import {
    clearApiKeySession,
    setApiKeySession,
    waitForApiKeyMessage,
} from '@/shared/utils/apiKeySession';
import { getLicenseBlockStatus, isAuthGracePeriod } from '@/shared/utils/license';
import type { License, LicenseBlockStatus, LicenseStatusResponse } from '@/shared/utils/license';
import ApiKeyEntryStatus from '@/features/identity/components/ApiKeyEntryStatus';
import type { ApiKeyEntryFailure } from '@/features/identity/components/ApiKeyEntryStatus';
import { ROUTES } from '@/shared/constants/routes';
import { safeRedirectPath } from '@/shared/utils/safeRedirect';
import { isAxiosResponse } from '@/shared/utils/apiResponse';
import type { Schemas } from '@/types/api';
import PageHead from '@/shared/components/PageHead';

// 라이선스 상태별 알림 다이얼로그 i18n 키 (관리자 로그인 화면과 동일, 모든 상태에서 진입 허용)
const LICENSE_DIALOG_CONFIG: Partial<Record<LicenseBlockStatus, ApiKeyEntryFailure>> = {
    NOT_ISSUED: {
        titleKey: 'admin.noLicenseDialog.title',
        descKey: 'admin.noLicenseDialog.desc',
    },
    SEAT_EXCEEDED: {
        titleKey: 'licenseDialog.seatExceeded.title',
        descKey: 'licenseDialog.seatExceeded.message',
    },
    EXPIRED: {
        titleKey: 'admin.licenseExpiredDialog.title',
        descKey: 'admin.licenseExpiredDialog.desc',
    },
    AUTH_FAILED: {
        titleKey: 'admin.licenseAuthFailDialog.title',
        descKey: 'admin.licenseAuthFailDialog.desc',
    },
};

const AUTH_FAILURE: ApiKeyEntryFailure = {
    titleKey: 'common.errorPage.authFail.title',
    descKey: 'common.errorPage.authFail.desc',
};

/** developers iframe 진입 — 부모 창이 보낸 관리자 API Key 로 진입 */
export default function AdminApiKeyLogin() {
    const t = useTranslations();
    const router = useRouter();
    const { openDialog } = useDialog();
    const startedRef = useRef(false);
    const [failure, setFailure] = useState<ApiKeyEntryFailure | null>(null);

    useEffect(() => {
        if (!router.isReady || startedRef.current) return;
        startedRef.current = true;

        const fail = () => {
            clearAuth('ADMIN');
            setFailure(AUTH_FAILURE);
        };

        const enter = async () => {
            clearApiKeySession();
            const message = await waitForApiKeyMessage();
            if (!message) return fail();

            if (message.prefix) applyApiPrefix(message.prefix);
            setApiKeySession('ADMIN', message.apiKey, message.prefix);

            const userRes = await api.Get<Schemas['ApiResponseUserResponse']>('users', {}, null, {
                __roleType: 'ADMIN',
            });
            const user = isAxiosResponse(userRes) ? userRes.data?.data : undefined;
            if (!user) return fail();

            const result =
                await api.Get<NonNullable<LicenseStatusResponse>['data']>('config/license-status');
            let licenseStatus = getLicenseBlockStatus(result);
            // 차단 전 인증 실패 유예 중이면 인증 실패로 안내 (authStatus 는 admins/license 에만 있음)
            if (!licenseStatus && isAxiosResponse(result) && result.data?.state) {
                const licenseRes = await api.Get<NonNullable<License>>('admins/license');
                if (isAuthGracePeriod(isAxiosResponse(licenseRes) ? licenseRes.data : undefined))
                    licenseStatus = 'AUTH_FAILED';
            }

            // 응답 없음(NO_RESPONSE)은 안내 없이 진입
            const cfg = licenseStatus ? LICENSE_DIALOG_CONFIG[licenseStatus] : undefined;
            if (cfg) {
                await openDialog('alert', {
                    title: t(cfg.titleKey),
                    description: t(cfg.descKey),
                    cancelButtonName: '',
                });
            }

            if (user.userLanguage) setLanguage('ADMIN', user.userLanguage);
            // API Key 진입은 비밀번호 변경을 유도하지 않음
            removePasswordChangeRequired();

            const redirect = safeRedirectPath(router.query.redirect);
            router.replace(redirect || ROUTES.ADMIN_ACCOUNTS_USERS);
        };

        enter();
    }, [router.isReady]);

    return (
        <>
            <PageHead section="admin" />
            <ApiKeyEntryStatus failure={failure} />
        </>
    );
}
