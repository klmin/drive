import { createContext, useContext, useEffect, useState, type ReactNode } from 'react';
import { WINDOW_MESSAGE } from '@/shared/constants/events';
import { useUser } from '@/shared/context/UserContext';
import useWindowMessage from '@/shared/hooks/useWindowMessage';
import type { Schemas } from '@/types/api';
import api from '@/shared/utils/api';
import { isApiError } from '@/shared/utils/apiResponse';
import { isLoggedIn, isAdminArea } from '@/shared/utils/authTokens';

/** 폴더 트리(이동·복사 대상 고르기) */
export type ResourceTreeNode = Schemas['ResourceTreeResponse'];

type ResourcesContextValue = {
    resources: ResourceTreeNode[];
    refreshResources: () => void;
    getResources: () => Promise<void>;
};

const ResourcesContext = createContext<ResourcesContextValue | null>(null);

export function ResourcesProvider({ children }: { children: ReactNode }) {
    const [resources, setResources] = useState<ResourceTreeNode[]>([]);
    // 트리를 읽어 온 사용자 — null 은 아직 아무도 아님(어떤 user?.userSeq 와도 다르다)
    const [userSeq, setUserSeq] = useState<number | null | undefined>(null);
    const user = useUser();

    const [isFetched, setIsFetched] = useState(false);

    useWindowMessage(() => getResources(), WINDOW_MESSAGE.STOWBASE_RELOAD);

    useEffect(() => {
        if (userSeq !== user?.userSeq) setIsFetched(false);
        if (isFetched || !user || !isLoggedIn('USER')) return;

        getResources();
    }, [user, isFetched, userSeq]);

    const getResources = async () => {
        if (isAdminArea()) return;
        try {
            const res = await api.Get<Schemas['ApiResponseListResourceTreeResponse']>(
                'resources/tree',
                {}
            );

            if (!isApiError(res) && res?.data?.data) {
                const userSeq = user?.userSeq;
                setResources(res.data.data);
                setIsFetched(true);
                setUserSeq(userSeq);
            }
        } catch (error) {
            console.error('Failed to fetch resources:', error);
        }
    };

    const refreshResources = () => {
        setIsFetched(false);
    };

    const value = { resources, refreshResources, getResources };

    return <ResourcesContext.Provider value={value}>{children}</ResourcesContext.Provider>;
}

export function useResources(): ResourcesContextValue {
    const context = useContext(ResourcesContext);
    if (!context) {
        throw new Error('useResources must be used within a ResourcesProvider');
    }
    return context;
}
