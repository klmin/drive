import { createContext, useContext, useEffect, useState, type ReactNode } from 'react';
import { useRouter } from '@/shared/hooks/useRouter';
import api from '@/shared/utils/api';
import { isAxiosResponse } from '@/shared/utils/apiResponse';
import {
    toLicenseBanner,
    type AdminLicense,
    type LicenseBanner,
    type LicenseStatusResponse,
} from '@/shared/utils/license';

type LicenseContextValue = {
    banner: LicenseBanner | null;
    paidWhiteLabel: boolean;
    refreshLicense: () => Promise<void>;
};

const LicenseContext = createContext<LicenseContextValue | null>(null);

export function LicenseProvider({ children }: { children: ReactNode }) {
    const router = useRouter();
    const [banner, setBanner] = useState<LicenseBanner | null>(null);
    const [paidWhiteLabel, setPaidWhiteLabel] = useState(false);

    const refreshLicense = async () => {
        const [res, statusRes] = await Promise.all([
            api.Get<AdminLicense>('admins/license', {}),
            api.Get<NonNullable<LicenseStatusResponse>['data']>('config/license-status', {}),
        ]);
        if (isAxiosResponse(statusRes) && statusRes.data?.enforcementDisabled) {
            setPaidWhiteLabel(true);
            setBanner(null);
            return;
        }

        // 라이선스 오류 본문은 ApiResponse 봉투가 아니다({ code, error } — result 없음). isApiError 로 가르지 않는다
        const failCode =
            res && !isAxiosResponse(res) ? (res as { code?: unknown }).code : undefined;
        // 미등록, 예전 형식(6997) 모두 새로 등록해야 하므로 미등록 배너
        if (failCode === 6998 || failCode === 6997) {
            setBanner({ status: 'NOT_ISSUED' });
        }
        if (!isAxiosResponse(res) || res.status !== 200) return;

        setPaidWhiteLabel(res.data?.paidWhiteLabel || false);
        setBanner(toLicenseBanner(res.data, statusRes));
    };

    // 다른 탭에서의 변경(시트 활성화/비활성화, 삭제 등)을 반영하기 위해 메뉴 라우팅 시마다 재조회
    useEffect(() => {
        refreshLicense();
    }, [router.pathname]);

    const value = { banner, paidWhiteLabel, refreshLicense };

    return <LicenseContext.Provider value={value}>{children}</LicenseContext.Provider>;
}

export function useLicense(): LicenseContextValue {
    const context = useContext(LicenseContext);
    if (!context) {
        throw new Error('useLicense must be used within a LicenseProvider');
    }
    return context;
}
