import type { Ok } from '@/types/api';
import api from '@/shared/utils/api';
import { body } from '@/shared/utils/apiResponse';
import { inferRoleFromPath } from '@/shared/utils/authTokens';

/** 최근 문서함 등록 — 성공 여부를 돌려준다(익명은 등록하지 않고 성공 처리) */
export const registerRecent = async (
    resourceSeq: number,
    ss: number | string = ''
): Promise<boolean> => {
    if (inferRoleFromPath() === 'ANONYMOUS') return true;
    try {
        const res = await api.Post<Ok<'/api/v1/recent', 'post'>>('recent', {
            rs: resourceSeq,
            ss: ss,
        });

        return body(res)?.code === 200;
    } catch (error) {
        console.error('registerRecent', error);
        return false;
    }
};
