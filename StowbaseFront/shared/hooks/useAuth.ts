import { useEffect, useRef, useState } from 'react';
import type { User } from '@/shared/context/UserContext';
import { useRouter } from '@/shared/hooks/useRouter';
import type { Schemas } from '@/types/api';
import api from '@/shared/utils/api';
import { isAxiosResponse } from '@/shared/utils/apiResponse';
import {
    isLoggedIn,
    clearAuth,
    inferRoleFromPath,
    saveAuth,
    type Role,
} from '@/shared/utils/authTokens';

/** undefined = 확인 중, null = 로그인 안 됨 */
type AuthUser = User | null | undefined;

/**
 * 현재 경로 역할의 사용자와 그 결과를 확인한 경로 — probe 면 로그인 표시가 없어도 users 로 한 번 확인하고,
 * 성공하면 표시를 되살린다
 */
export default function useAuth({ probe = false }: { probe?: boolean } = {}): [
    AuthUser,
    string | null,
] {
    const router = useRouter();
    const [auth, setAuth] = useState<{ user: AuthUser; checkedPath: string | null }>({
        user: undefined,
        checkedPath: null,
    });

    // 마지막으로 users를 호출했던 role 기억 -> 달라지면 users api 재호출하도록
    const lastAuthRef = useRef<{ role: Role | null }>({ role: null });
    // 응답 전에 경로가 바뀌면 이전 요청 결과를 버리기 위한 순번
    const requestSeqRef = useRef(0);

    useEffect(() => {
        if (!router.isReady) return;

        const role = inferRoleFromPath();
        const marked = isLoggedIn(role);
        const path = router.asPath;

        if (!marked && !probe) {
            lastAuthRef.current = { role: null };
            requestSeqRef.current += 1;
            setAuth({ user: null, checkedPath: path });
            return;
        }

        // 같은 role 로그인이면 users 재호출x (페이지 단순 이동 시 users 재호출방지)
        if (marked && lastAuthRef.current.role === role) return;

        lastAuthRef.current = { role };
        const seq = ++requestSeqRef.current;
        const isStale = () => seq !== requestSeqRef.current;
        const settle = (user: User | null) => setAuth({ user, checkedPath: path });
        // 표시 없이 확인하는 동안 가드가 로그인 화면으로 보내지 않도록 결과 전 상태로
        if (!marked) setAuth({ user: undefined, checkedPath: null });

        (async () => {
            try {
                const res = await api.Get<Schemas['ApiResponseUserResponse']>('users', {}, null, {
                    __roleType: role,
                    __probe: !marked,
                });
                // 응답 전에 경로가 바뀌었으면 쿠키·상태를 건드리지 않음
                if (isStale()) return;

                // 응답 모양과 무관하게 status 를 본다. 실패 값이 null·undefined 면 여기서 던져 catch 로 간다
                if ((res as { status?: unknown }).status === 401) {
                    settle(null);
                    clearAuth(role);
                    return;
                }
                const found = (isAxiosResponse(res) ? res.data?.data : undefined) ?? null;
                if (!marked) {
                    if (found) saveAuth(role, found);
                    else lastAuthRef.current = { role: null };
                }
                settle(found);
            } catch {
                if (!isStale()) settle(null);
            }
        })();
    }, [router.isReady, router.asPath]);
    // route 변경 시 useEfrect 실행, role 로그인 변경 시에만 users 재호출

    return [auth.user, auth.checkedPath];
}
