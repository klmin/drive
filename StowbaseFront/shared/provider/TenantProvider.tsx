import { createContext, useContext, useEffect, useMemo, type ReactNode } from 'react';
import { getTenantPrefix, getTenantSlug, isInvalidTenantPath } from '@/shared/utils/tenantPrefix';
import { ROUTES } from '@/shared/constants/routes';

/** prefix: '' 또는 '/t/{slug}', slug: 없으면 null */
export type Tenant = { prefix: string; slug: string | null };

const TenantContext = createContext<Tenant | null>(null);

/** 현재 문서의 테넌트 정보 제공 */
export function TenantProvider({ children }: { children: ReactNode }) {
    const value = useMemo<Tenant>(() => ({ prefix: getTenantPrefix(), slug: getTenantSlug() }), []);
    const isInvalid = useMemo(() => isInvalidTenantPath(), []);

    // /t, /t/ 처럼 테넌트 값이 없으면 하위(loadConfig·API 호출) 마운트 없이 에러 페이지로 이동
    useEffect(() => {
        // eslint-disable-next-line no-restricted-syntax -- 테넌트가 없으므로 접두 없는 루트 오류 페이지로 보낸다
        if (isInvalid) window.location.replace(ROUTES.ERROR_PAGE_TENANT);
    }, [isInvalid]);

    if (isInvalid) return null;

    return <TenantContext.Provider value={value}>{children}</TenantContext.Provider>;
}

export const useTenantContext = (): Tenant => {
    const context = useContext(TenantContext);
    if (!context) throw new Error('useTenantContext must be used within TenantProvider');
    return context;
};
