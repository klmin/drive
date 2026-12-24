import { createContext, useContext, useEffect, useState, type ReactNode } from 'react';
import type { Schemas } from '@/types/api';
import api from '@/shared/utils/api';
import { isApiError } from '@/shared/utils/apiResponse';
import { LICENSE_PLAN } from '@/shared/utils/license';

export type BrandingConfig = {
    tabTitle: string | null;
    serviceName: string | null;
    /** 라이선스 플랜(SUB_CATEGORY), 미등록·테넌트 없음은 null */
    plan: string | null;
};

const BrandingConfigContext = createContext<BrandingConfig | null>(null);

const KNOWN_PLANS: readonly string[] = Object.values(LICENSE_PLAN);

export function BrandingConfigProvider({ children }: { children: ReactNode }) {
    const [tabTitle, setTabTitle] = useState<string | null>(null);
    const [serviceName, setServiceName] = useState<string | null>(null);
    const [plan, setPlan] = useState<string | null>(null);

    useEffect(() => {
        (async () => {
            const res = await api.Get<Schemas['BrandingMetaResponse']>('branding', {});
            if (!isApiError(res) && res?.status === 200) {
                setTabTitle(res.data?.tabTitle || 'Stowbase');
                setServiceName(res.data?.serviceName || 'Stowbase');
                const plan = res.data?.plan || null;
                // 새 플랜 추가 감지용 — 목록에 없는 값은 워터마크 미노출로 처리된다
                if (plan && !KNOWN_PLANS.includes(plan)) {
                    console.warn(`[license] unknown plan: ${plan}`);
                }
                setPlan(plan);
            }
        })();
    }, []);

    return (
        <BrandingConfigContext.Provider value={{ tabTitle, serviceName, plan }}>
            {children}
        </BrandingConfigContext.Provider>
    );
}

export const useBrandingConfigContext = (): BrandingConfig => {
    const context = useContext(BrandingConfigContext);
    if (!context)
        throw new Error('useBrandingConfigContext must be used within BrandingConfigProvider');
    return context;
};
