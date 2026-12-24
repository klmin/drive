import { useEffect, useState } from 'react';
import { getThumbnail } from '@/features/drive/apis/resourceApi';

/** 서버가 만드는 동안 다시 묻는 간격 — 다 쓰면 그만두고, 다음에 고를 때 다시 묻는다 */
const RETRY_DELAYS_MS = [1000, 2000, 4000, 8000];

/**
 * 파일 썸네일의 object URL — 없거나 아직이면 null
 * @param contentVersion 내용이 바뀌면 달라지는 값 — 고른 채로 새 버전을 올려도 다시 받는다
 */
export default function useThumbnail(
    resourceSeq?: number | null,
    ss?: number | string | null,
    contentVersion?: string | null
): string | null {
    const [url, setUrl] = useState<string | null>(null);

    useEffect(() => {
        setUrl(null);
        if (!resourceSeq) return;
        let active = true;
        let timer: ReturnType<typeof setTimeout> | undefined;
        let objectUrl: string | undefined;

        const load = async (attempt: number) => {
            const thumbnail = await getThumbnail(resourceSeq, ss).catch(() => null);
            if (!active || !thumbnail) return;
            if (thumbnail === 'pending') {
                if (attempt < RETRY_DELAYS_MS.length) {
                    timer = setTimeout(() => load(attempt + 1), RETRY_DELAYS_MS[attempt]);
                }
                return;
            }
            objectUrl = URL.createObjectURL(thumbnail);
            setUrl(objectUrl);
        };
        load(0);

        return () => {
            active = false;
            clearTimeout(timer);
            if (objectUrl) URL.revokeObjectURL(objectUrl);
        };
    }, [resourceSeq, ss, contentVersion]);

    return url;
}
