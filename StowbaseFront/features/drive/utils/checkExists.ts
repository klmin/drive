import type { Schemas } from '@/types/api';
import api from '@/shared/utils/api';
import { isAxiosResponse } from '@/shared/utils/apiResponse';

/** 이름 중복을 확인할 항목 — 공유받은 위치면 ss 또는 sharedByUserSeq */
export type ExistsItem = {
    ss?: number | string | null;
    sharedByUserSeq?: number | string | null;
    userSeq?: number | string | null;
    resourceName?: string | null;
    resourceType?: string | null;
};

/** 중복 없음이면 true(onClick 실행), 같은 이름이 있으면 그 resourceSeq, 실패면 false */
export default async function checkExists(
    item: ExistsItem | null | undefined,
    pfs?: number | string | null,
    onClick: (() => void) | null = () => {}
): Promise<boolean | { resourceSeq: number }> {
    const res = await api.Get<Schemas['ApiResponseResourceExistsResponse']>(`resources/exists`, {
        params: {
            ss: item?.ss || item?.sharedByUserSeq || item?.userSeq,
            pfs: pfs || undefined,
            rn: item?.resourceName || undefined,
            rt: item?.resourceType,
        },
    });

    // 중복 아님 ex) {"result":true,"code":200,"message":"OK"}
    // 중복 ex) {"result":true,"code":200,"message":"OK","data":{"resourceSeq":37432}}

    const body = isAxiosResponse(res) ? res.data : undefined;
    const resourceSeq = body?.data?.resourceSeq;
    // console.log('res?.data', res?.data);

    if (body?.code === 200 && !resourceSeq) {
        // 중복 조회 통과 -> 바로 업로드 가능
        if (onClick) onClick();
        return true;
    } else if (body?.code === 200 && resourceSeq) {
        // 중복 이름 존재하면 그 resourceSeq 전달
        return { resourceSeq };
    } else {
        // 기타 오류
        return false;
    }
}
