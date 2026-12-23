import { useBrandingConfigContext, type BrandingConfig } from '@/provider/BrandingConfigProvider';

export default function useBrandingConfig(): BrandingConfig {
    const { tabTitle, serviceName, plan } = useBrandingConfigContext();
    return {
        tabTitle,
        serviceName,
        plan,
    };
}
