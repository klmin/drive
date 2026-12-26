import api from '@/shared/utils/api';
import { body } from '@/shared/utils/apiResponse';
import type { Schemas } from '@/types/api';

export type Version = Schemas['ResourceVersionListResponse'];

/** 비교할 두 버전. 현재 버전은 버전 번호(resourceVersionSeq)가 없다 */
const pairParams = (from: Version, to: Version, ss: number | undefined) => ({
    ss,
    from: from.resourceVersionSeq,
    to: to.resourceVersionSeq ?? undefined,
});

/** 두 버전의 글자 비교 */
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
                params: pairParams(from, to, ss),
                signal,
            }
        )
    );

/** 바뀐 점의 AI 요약 — 바뀐 글이 조직이 설정한 AI 서비스로 나간다 */
export const summarizeChanges = async (
    from: Version,
    to: Version,
    ss: number | undefined,
    signal: AbortSignal
) =>
    body(
        await api.Post<Schemas['ApiResponseVersionSummaryResponse']>(
            `resources/${from.resourceSeq}/versions/compare/summary`,
            null,
            null,
            { params: pairParams(from, to, ss), signal }
        )
    );
