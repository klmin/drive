import { createContext, useContext, useEffect, useState, type ReactNode } from 'react';
import type { Schemas } from '@/types/api';
import api from '@/shared/utils/api';
import { isApiError } from '@/shared/utils/apiResponse';

export type LoginConfig = Schemas['LoginConfigResponse'];

type LoginConfigContextValue = {
    /** null = 아직 안 읽음, undefined = 응답에 data 가 없었음 */
    loginConfig: LoginConfig | null | undefined;
    refetchLoginConfig: () => void;
};

const LoginConfigContext = createContext<LoginConfigContextValue | null>(null);

/** @param enabled false 면 조회하지 않음 (로그인 설정을 쓰지 않는 관리자·슈퍼관리자 영역) */
export function LoginConfigProvider({
    children,
    enabled = true,
}: {
    children: ReactNode;
    enabled?: boolean;
}) {
    const [loginConfig, setLoginConfig] = useState<LoginConfig | null | undefined>(null);

    const fetchLoginConfig = () => {
        api.Get<Schemas['ApiResponseLoginConfigResponse']>('auth/login-config').then(res => {
            if (!isApiError(res) && res?.data?.code === 200) {
                setLoginConfig(res.data.data);
            }
        });
    };

    useEffect(() => {
        if (enabled && !loginConfig) fetchLoginConfig();
    }, [enabled]);

    return (
        <LoginConfigContext.Provider value={{ loginConfig, refetchLoginConfig: fetchLoginConfig }}>
            {children}
        </LoginConfigContext.Provider>
    );
}

export const useLoginConfigContext = (): LoginConfigContextValue => {
    const context = useContext(LoginConfigContext);
    if (!context) throw new Error('useLoginConfigContext must be used within LoginConfigProvider');
    return context;
};
