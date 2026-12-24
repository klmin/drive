import { useMemo } from 'react';
import { useLocation, useNavigate } from 'react-router';
import { matchPage, NOT_FOUND } from '@/shared/routing/pages';
import { stripTenantPrefix, tenantHref } from '@/shared/utils/tenantPrefix';
import { parseQuery, resolveUrl } from '@/shared/utils/routeUrl';
import type { Url } from '@/shared/utils/routeUrl';
import type { Query } from '@/shared/utils/queryString';

type NavigateOptions = { shallow?: boolean };
type Navigate = (url: Url, as?: undefined, options?: NavigateOptions) => Promise<boolean>;

/** 화면이 쓰는 라우터. 경로는 모두 테넌트 접두(/t/{slug})를 뗀 앱 내부 경로다 */
export type Router = {
    /** 화면 경로(끝 슬래시 없음), 없는 화면이면 `/404` */
    pathname: string;
    query: Query;
    /** 쿼리·해시까지 포함한 현재 주소 */
    asPath: string;
    /** 주소를 항상 바로 읽을 수 있어 늘 true */
    isReady: boolean;
    push: Navigate;
    replace: Navigate;
    back: () => void;
    reload: () => void;
};

/**
 * 테넌트 접두를 반영한 React Router 래퍼 — 접두는 router 의 basename 이 붙이고 뗀다.
 * 앱에 없는 경로나 다른 사이트 주소는 문서 이동으로 넘긴다.
 */
export function useRouter(): Router {
    const location = useLocation();
    const navigate = useNavigate();

    return useMemo<Router>(() => {
        const go = async (url: Url, replace: boolean): Promise<boolean> => {
            const target = resolveUrl(url, new URL(window.location.href));
            const path = stripTenantPrefix(target.pathname);

            if (target.origin !== window.location.origin || matchPage(path) === NOT_FOUND) {
                const href =
                    target.origin === window.location.origin
                        ? // 출처를 붙여 `//evil` 같은 경로가 다른 사이트 주소로 읽히지 않게 한다
                          target.origin + tenantHref(path) + target.search + target.hash
                        : target.href;

                window.location[replace ? 'replace' : 'assign'](href);
                return false;
            }

            const to = path + target.search + target.hash;
            const { pathname, search, hash } = window.location;
            // 같은 주소로 다시 이동하면 방문 기록을 쌓지 않는다
            const same = to === stripTenantPrefix(pathname) + search + hash;
            await navigate(to, { replace: replace || same });
            return true;
        };

        return {
            pathname: matchPage(location.pathname),
            query: parseQuery(location.search),
            asPath: location.pathname + location.search + location.hash,
            isReady: true,
            push: url => go(url, false),
            replace: url => go(url, true),
            back: () => window.history.back(),
            reload: () => window.location.reload(),
        };
    }, [location, navigate]);
}
