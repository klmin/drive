import { createContext, useEffect, useState, type ReactNode } from 'react';
import { loadConfig, type AppConfig } from '@/shared/provider/configLoader';

export const AppConfigContext = createContext<AppConfig | null>(null);

export function AppProvider({ children }: { children: ReactNode }) {
    const [config, setConfig] = useState<AppConfig | null>(null);

    useEffect(() => {
        async function init() {
            const cfg = await loadConfig();
            setConfig(cfg);
        }
        init();
    }, []);

    if (!config) {
        // 아직 설정 안 불러왔을 때 로딩 화면
        // return <div>Loading configuration...</div>;
        return null;
    }

    return <AppConfigContext.Provider value={config}>{children}</AppConfigContext.Provider>;
}
