import api from '@/shared/utils/api';
import { body } from '@/shared/utils/apiResponse';
import type { Schemas } from '@/types/api';

export type Version = Schemas['ResourceVersionListResponse'];

/** 두 버전의 글자 비교. 현재 버전은 버전 번호(resourceVersionSeq)가 없다 */
export const compareVersions = async (
    from: Version,
    to: Version,
    ss: number | undefined,
    signal: AbortSignal
) =>
    body(
        await api.Get<Schemas['ApiResponseVersionCompareResponse']>(
            `resources/${from.resourceSeq}/versions/compare`,
            {
                params: {
                    ss,
                    from: from.resourceVersionSeq,
                    to: to.resourceVersionSeq ?? undefined,
                },
                signal,
            }
        )
    );
