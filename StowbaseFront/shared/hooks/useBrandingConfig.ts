import {
    useBrandingConfigContext,
    type BrandingConfig,
} from '@/shared/provider/BrandingConfigProvider';

export default function useBrandingConfig(): BrandingConfig {
    const { tabTitle, serviceName, plan } = useBrandingConfigContext();
    return {
        tabTitle,
        serviceName,
        plan,
    };
}
