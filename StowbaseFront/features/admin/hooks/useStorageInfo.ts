import { useEffect, useState } from 'react';
import type { Schemas } from '@/types/api';
import api from '@/shared/utils/api';
import { isApiError } from '@/shared/utils/apiResponse';

/** 관리자 시스템 설정의 스토리지 연결 정보(화면 표시용) */
export type StorageInfo = {
    storageType: string;
    accessKey: string;
    secretKey: string | undefined;
    bucketName: string;
    region: string;
    endPoint: string;
    status: 'OK' | 'FAIL';
};

export const useStorageInfo = (): { storageInfo: StorageInfo | null; isCeph: boolean } => {
    const [storageInfo, setStorageInfo] = useState<StorageInfo | null>(null);
    const [isCeph, setIsCeph] = useState(false);

    useEffect(() => {
        let mounted = true;

        const fetchStorageInfo = async () => {
            try {
                const res = await api.Get<Schemas['ApiResponseStorageResponse']>(
                    'admins/system-config/storage',
                    {}
                );

                if (!mounted) return;

                if (!isApiError(res) && res?.status === 200) {
                    const data = res?.data?.data;

                    setStorageInfo({
                        storageType: data?.storageType || '',
                        accessKey: data?.accessKey || '',
                        secretKey: data?.secretKey ?? undefined,
                        bucketName: data?.bucketName || '',
                        region: data?.region || '',
                        endPoint: data?.endPoint || '',
                        status: data?.status ? 'OK' : 'FAIL',
                    });

                    setIsCeph(data?.storageType === 'CEPH');
                }
            } catch (err) {
                console.error(err);
            }
        };

        fetchStorageInfo();

        return () => {
            mounted = false;
        };
    }, []);

    return {
        storageInfo,
        isCeph,
    };
};
