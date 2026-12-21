'use client';

import { createContext, useContext, useEffect, useState, type ReactNode } from 'react';
import { WINDOW_MESSAGE } from '@/constants/events';
import useWindowMessage from '@/hooks/useWindowMessage';
import type { Schemas } from '@/types/api';
import api from '@/utils/api';
import { isApiError } from '@/utils/apiResponse';
import { isLoggedIn, isAdminArea } from '@/utils/authTokens';

export type Quota = Schemas['UserQuotaResponse'];

type QuotaContextValue = {
    quota: Quota | null;
    refreshQuota: () => void;
};

const QuotaContext = createContext<QuotaContextValue | null>(null);

export function QuotaProvider({ children }: { children: ReactNode }) {
    const [quota, setQuota] = useState<Quota | null>(null);
    const [isFetched, setIsFetched] = useState(false);

    useWindowMessage(() => getQuota(), WINDOW_MESSAGE.QUOTA_RELOAD);

    useEffect(() => {
        if (isFetched || !isLoggedIn('USER')) return;

        getQuota();
    }, [isLoggedIn, isFetched]);

    const getQuota = async () => {
        if (isAdminArea()) return;
        try {
            const res = await api.Get<Schemas['ApiResponseUserQuotaResponse']>('users/quota', {});

            if (!isApiError(res) && res?.data?.data) {
                setQuota(res.data.data);
                setIsFetched(true);
            }
            console.log('quota');
        } catch (error) {
            console.error('Failed to fetch resources:', error);
        }
    };

    const refreshQuota = () => {
        setIsFetched(false);
    };

    const value = { quota, refreshQuota };

    return <QuotaContext.Provider value={value}>{children}</QuotaContext.Provider>;
}

export function useQuota(): QuotaContextValue {
    const context = useContext(QuotaContext);
    if (!context) {
        throw new Error('useQuota must be used within a ResourcesProvider');
    }
    return context;
}
