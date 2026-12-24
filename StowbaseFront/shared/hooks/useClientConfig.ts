import { useClientConfigContext, type ClientConfig } from '@/shared/provider/ClientConfigProvider';

export type ClientConfigState = ClientConfig & {
    isSystemManaged: boolean;
    isSingleUser: boolean;
};

export default function useClientConfig(): ClientConfigState {
    const {
        officeEnabled,
        officeHttps,
        shareEnabled,
        intellectEnabled,
        documentAiEnabled,
        assistantSearchEnabled,
        isMultiTenant,
        tenantType,
        userMode,
    } = useClientConfigContext();

    return {
        officeEnabled,
        // TFO 접속 주소가 https 인지(응답 전에는 null)
        officeHttps,
        shareEnabled,
        intellectEnabled,
        // AI 요약 등 문서 AI 기능 사용 가능(응답 전에는 null)
        documentAiEnabled,
        // AI 어시스턴트에서 자연어로 파일 찾기(응답 전에는 null)
        assistantSearchEnabled,
        isMultiTenant,
        tenantType,
        userMode,
        // 외부 시스템이 관리하는 테넌트 — 설정 저장 등이 막혀 있어 화면에서 미리 비활성화한다(응답 전에는 false)
        isSystemManaged: tenantType === 'SYSTEM_MANAGED',
        // 계정이 보호 계정 하나뿐인 SYSTEM_MANAGED 테넌트 — 계정 추가·API Key 발급이 막힌다(응답 전에는 false)
        isSingleUser: tenantType === 'SYSTEM_MANAGED' && userMode === 'SINGLE',
    };
}
