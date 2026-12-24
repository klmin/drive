import type { Ok, Schemas } from '@/types/api';
import api from '@/shared/utils/api';
import { isApiError, isAxiosResponse } from '@/shared/utils/apiResponse';

type ResourceDetail = '/api/v1/resources/{resourceSeq}';

/** 브레드크럼 한 칸 */
export type FolderInfo = {
    resourceSeq: number | string | null | undefined;
    resourceName: string | null | undefined;
    ss: number | string | null | undefined;
    userSeq: number | null | undefined;
};

// 리소스 상세 정보 — 번호가 없으면(목록에서 빠진 항목 등) 조회가 실패해 undefined
export const getResourceDetail = async (
    resourceSeq: number | string | null | undefined,
    { ss, d }: { ss?: number | string | null; d?: boolean } = {}
): Promise<Schemas['ResourceDetailResponse'] | undefined> => {
    try {
        const res = await api.Get<Ok<ResourceDetail, 'get'>>(`resources/${resourceSeq}`, {
            // d: 휴지통 리소스 조회
            params: { ss: ss || undefined, d: d || undefined },
        });
        if (!isApiError(res) && res?.status === 200) return res.data.data;
    } catch (e) {
        console.error('Failed to fetch resource detail', e);
    }
};

// 파일 썸네일 — 아직 만드는 중이면 'pending', 만들 수 없거나 실패하면 null
export const getThumbnail = async (
    resourceSeq: number,
    ss?: number | string | null
): Promise<Blob | 'pending' | null> => {
    const res = await api.Get<Blob>(`files/${resourceSeq}/thumbnail`, {
        params: { ss: ss || undefined },
        responseType: 'blob',
    });
    if (!isAxiosResponse(res)) return null;
    if (res.status === 202) return 'pending';
    return res.status === 200 ? res.data : null;
};

// 현재 폴더의 부모 폴더 리스트
export const getParentFolderInfoList = async (
    resourceSeq: number | string | null | undefined,
    ss?: number | string | null
): Promise<FolderInfo[]> => {
    let folderList: FolderInfo[] = [];
    try {
        if (resourceSeq) {
            const res = await api.Get<Ok<ResourceDetail, 'get'>>(`resources/${resourceSeq}`, {
                params: {
                    ss: ss || '',
                },
            });

            if (!isApiError(res) && res?.status === 200) {
                const data = res?.data?.data;
                if (!data) throw new TypeError('resource detail has no data');

                const {
                    fullPath = '',
                    fullPathSeq = '',
                    resourceSeq,
                    resourceName,
                    userSeq,
                } = data;

                const seqList = [...(fullPathSeq || '').split('/').filter(Boolean), resourceSeq];
                const nameList = [...(fullPath || '').split('/').filter(Boolean), resourceName];
                folderList = seqList.map((seq, idx) => ({
                    resourceSeq: seq,
                    resourceName: nameList[idx],
                    ss,
                    userSeq,
                }));
            }
        }
    } catch (err) {
        console.error('폴더의 부모 폴더 리스트 가져오기 실패: ', err);
    } finally {
        return folderList;
    }
};
