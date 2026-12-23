import { createBrowserRouter } from 'react-router';
import App from '@/App';
import RouteError from '@/routing/RouteError';
import { loadPage, NOT_FOUND, PAGES } from '@/routing/pages';
import { getTenantPrefix } from '@/utils/tenantPrefix';

/** 테넌트 접두(/t/{slug})는 basename 으로 뗀다 — 화면 코드는 접두 없는 경로만 다룬다 */
export const router = createBrowserRouter(
    [
        {
            Component: App,
            ErrorBoundary: RouteError,
            HydrateFallback: () => null,
            children: [...PAGES.keys()].map(path => ({
                path: path === NOT_FOUND ? '*' : path,
                caseSensitive: true,
                lazy: () => loadPage(path),
            })),
        },
    ],
    { basename: getTenantPrefix() || '/' }
);
