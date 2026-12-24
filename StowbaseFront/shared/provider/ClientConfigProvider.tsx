import {
    createContext,
    useContext,
    useEffect,
    useMemo,
    useRef,
    useState,
    type ReactNode,
} from 'react';
import { APP_EVENT } from '@/shared/constants/events';
import type { Schemas } from '@/types/api';
import api from '@/shared/utils/api';
import { isApiError } from '@/shared/utils/apiResponse';
import { isLoggedIn, inferRoleFromPath } from '@/shared/utils/authTokens';

type TenantConfig = Schemas['TenantConfigResponse'];

/** null = 아직 모름(/config 응답 전) */
export type ClientConfig = {
    officeEnabled: boolean | null;
    /** TFO 접속 주소가 https 인지 — 오피스가 켜졌을 때 한 번만 읽는다 */
    officeHttps: boolean | null;
    shareEnabled: boolean | null;
    intellectEnabled: boolean | null;
    /** 문서 AI(AI 요약) — 서버에서 켜져 있고 테넌트가 사용으로 설정했을 때만 true */
    documentAiEnabled: boolean | null;
    /** AI 어시스턴트 자연어 파일 찾기 — 문서 AI 가 켜져 있고 서버 토글도 켜졌을 때만 true */
    assistantSearchEnabled: boolean | null;
    isMultiTenant: boolean | null;
    /** 테넌트 유형·사용자 모드 — 생성 후 바뀌지 않아 한 번만 읽는다 */
    tenantType: TenantConfig['tenantType'] | null;
    userMode: TenantConfig['userMode'] | null;
};

const ClientConfigContext = createContext<ClientConfig | null>(null);

const debounce = <A extends unknown[]>(fn: (...args: A) => void, delay: number) => {
    let timer: ReturnType<typeof setTimeout> | undefined;
    const debounced = (...args: A) => {
        clearTimeout(timer);
        timer = setTimeout(() => fn(...args), delay);
    };
    return debounced;
};

export function ClientConfigProvider({ children }: { children: ReactNode }) {
    const [officeEnabled, setOfficeEnabled] = useState<boolean | null>(null);
    const [shareEnabled, setShareEnabled] = useState<boolean | null>(null);
    const [intellectEnabled, setIntellectEnabled] = useState<boolean | null>(null);
    const [documentAiEnabled, setDocumentAiEnabled] = useState<boolean | null>(null);
    const [assistantSearchEnabled, setAssistantSearchEnabled] = useState<boolean | null>(null);
    const [isMultiTenant, setIsMultiTenant] = useState<boolean | null>(null);
    const [tenantType, setTenantType] = useState<ClientConfig['tenantType']>(null);
    const [userMode, setUserMode] = useState<ClientConfig['userMode']>(null);
    const tenantConfigLoadedRef = useRef(false);
    const [officeHttps, setOfficeHttps] = useState<boolean | null>(null);
    const officeConfigLoadedRef = useRef(false);

    const fetchTenantConfig = () => {
        if (tenantConfigLoadedRef.current) return;
        tenantConfigLoadedRef.current = true;
        api.Get<Schemas['ApiResponseTenantConfigResponse']>('config/tenant')
            .then(res => {
                if (isApiError(res) || res?.status !== 200) {
                    tenantConfigLoadedRef.current = false;
                    return;
                }
                const data = res.data?.data;
                setTenantType(data?.tenantType ?? null);
                setUserMode(data?.userMode ?? null);
            })
            .catch(() => {
                tenantConfigLoadedRef.current = false;
            });
    };

    const fetchOfficeConfig = () => {
        if (officeConfigLoadedRef.current) return;
        officeConfigLoadedRef.current = true;
        api.Get<Schemas['ApiResponseOfficeResponse']>('config/office')
            // 실패하면 재시도 없이 기존 방식(iframe 미리보기)으로 둔다 — api-response 재조회 반복 방지
            .then(res =>
                setOfficeHttps(
                    isApiError(res) || res?.status !== 200 || res.data?.data?.officeHttps !== false
                )
            )
            .catch(() => setOfficeHttps(true));
    };

    const fetchClientConfig = () => {
        // 미인증 상태(MFA·비밀번호 재설정 등 인증 전 페이지)에서는 호출 생략 —
        // config는 인증 필요 API라 401(AUTH_002)이 나고 handleAuthError가 로그인으로 튕겨버린다.
        // 로그인 완료 응답이 api-response 이벤트를 발행하므로 로그인하면 자동 재시도된다.
        // 조회하지 않거나 실패하면 오피스는 아직 모를 때만 off 로 확정한다(미리보기 로딩이 끝나도록)
        const settleOfficeOff = () => setOfficeEnabled(prev => prev ?? false);
        const role = inferRoleFromPath();
        if (!isLoggedIn(role)) return settleOfficeOff();
        // 슈퍼어드민 영역은 config(테넌트 단위 API)를 소비하지 않는다 — 슈퍼어드민은 테넌트 없이(tenant-less) 호출되므로
        // 다중 테넌트 배포에서 404 만 나는 죽은 호출이라 생략한다.
        if (role === 'SUPER_ADMIN') return settleOfficeOff();
        fetchTenantConfig();
        api.Get<Schemas['ApiResponseClientConfigResponse']>('config')
            .then(res => {
                if (isApiError(res) || res?.status !== 200) return settleOfficeOff();

                const data = res.data?.data;

                setShareEnabled(data?.shareStatus === true);
                setIntellectEnabled(data?.intellectStatus === true);
                setDocumentAiEnabled(data?.documentAiStatus === true);
                setAssistantSearchEnabled(data?.assistantSearchStatus === true);
                setOfficeEnabled(data?.officeStatus === true);
                if (data?.officeStatus === true) fetchOfficeConfig();
                setIsMultiTenant((data?.tenantCount ?? 0) >= 2);
            })
            .catch(settleOfficeOff);
    };

    const debouncedFetch = useMemo(() => debounce(fetchClientConfig, 300), []);

    useEffect(() => {
        fetchClientConfig();
    }, []);

    useEffect(() => {
        window.addEventListener(APP_EVENT.API_RESPONSE, debouncedFetch);

        return () => {
            window.removeEventListener(APP_EVENT.API_RESPONSE, debouncedFetch);
        };
    }, [debouncedFetch]);

    return (
        <ClientConfigContext.Provider
            value={{
                officeEnabled,
                officeHttps,
                shareEnabled,
                intellectEnabled,
                documentAiEnabled,
                assistantSearchEnabled,
                isMultiTenant,
                tenantType,
                userMode,
            }}
        >
            {children}
        </ClientConfigContext.Provider>
    );
}

export const useClientConfigContext = (): ClientConfig => {
    const context = useContext(ClientConfigContext);
    if (!context)
        throw new Error('useClientConfigContext must be used within ClientConfigProvider');
    return context;
};
