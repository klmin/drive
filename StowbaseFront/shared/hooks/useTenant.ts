import { useTenantContext, type Tenant } from '@/shared/provider/TenantProvider';

export default function useTenant(): Tenant {
    const { prefix, slug } = useTenantContext();
    return {
        prefix,
        slug,
    };
}
