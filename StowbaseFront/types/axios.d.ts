import type { Role } from '@/shared/utils/authTokens';

/** `shared/utils/api` 가 요청 config 에 싣는 값 — axios 는 모르는 키라 그대로 err.config 로 돌아온다 */
declare module 'axios' {
    interface AxiosRequestConfig {
        /** 쓸 로그인 역할(`X-Stowbase-Role`). 없으면 현재 경로 기준 */
        __roleType?: Role;
        /** 로그인 표시 없이 로그인 여부를 확인하는 요청 — 401 때 이동하지 않고 본문을 돌려준다 */
        __probe?: boolean;
        /** 재발급 뒤 다시 보낸 요청 — 한 번만 재시도한다 */
        _retry?: boolean;
    }
}
