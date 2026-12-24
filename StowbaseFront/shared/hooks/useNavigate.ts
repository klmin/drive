import { useRouter } from '@/shared/hooks/useRouter';
import useDevice from '@/shared/hooks/useDevice';
import { tenantHref } from '@/shared/utils/tenantPrefix';

/** 앱 내부 경로로 이동 — 모바일은 새 페이지로, 데스크톱은 SPA 라우팅 */
const useNavigate = (): ((url: string) => void) => {
    const router = useRouter();
    const { isMobile } = useDevice();

    const navigate = (url: string) => {
        if (isMobile) {
            window.location.href = tenantHref(url);
        } else {
            router.push(url);
        }
    };

    return navigate;
};

export default useNavigate;
