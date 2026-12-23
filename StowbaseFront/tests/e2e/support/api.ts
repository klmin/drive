import { expect, request } from '@playwright/test';
import type { APIRequestContext } from '@playwright/test';
import { accounts, PASSWORD, SUBDOMAIN, TENANT } from './accounts';
import { BASE_URL } from '../../../playwright.config';

const LOGIN_API = { SUPER_ADMIN: 'super-admin/login', ADMIN: 'admin/login' } as const;

/** 테넌트 화면 주소의 앞부분 — PATH 모드는 경로 접두, SUBDOMAIN 모드는 테넌트 호스트 */
export const tenantBase = (slug: string): string =>
    SUBDOMAIN ? BASE_URL.replace('://', `://${slug}.`) : `/t/${slug}`;

/** 준비용 API — 화면을 거치지 않고 관리자로 로그인한 요청 컨텍스트 */
export async function apiLoginAs(
    role: keyof typeof LOGIN_API,
    userId: string,
    tenant?: string
): Promise<APIRequestContext> {
    const base = tenant ? tenantBase(tenant) : '';
    // Node 는 브라우저와 달리 *.localhost 를 풀지 못할 수 있다 — localhost 로 보내고 Host 로 테넌트를 알린다
    const host = SUBDOMAIN && base ? { Host: new URL(base).host } : undefined;
    const api = await request.newContext({
        baseURL: `${BASE_URL}${SUBDOMAIN ? '' : base}/api/v1/`,
        extraHTTPHeaders: { 'X-Stowbase-Role': role, ...host },
    });
    const res = await api.post(`auth/${LOGIN_API[role]}`, { data: { userId, encPwd: PASSWORD } });
    expect(res.status(), await res.text()).toBe(200);
    return api;
}

export const apiLogin = (name: 'superAdmin' | 'admin' | 'acmeAdmin'): Promise<APIRequestContext> =>
    apiLoginAs(accounts[name].role, accounts[name].id, name === 'acmeAdmin' ? TENANT : undefined);

export async function createTenant(
    superAdmin: APIRequestContext,
    slug: string,
    adminId: string
): Promise<void> {
    const domain = await superAdmin.get('super-admin/base-domain').then(r => r.json());
    const res = await superAdmin.post('super-admin/tenants', {
        data: {
            tn: slug,
            sd: slug,
            bs: domain.data.baseDomainSeq,
            e: adminId,
            n: '관리자',
            p: PASSWORD,
            tq: 1024 ** 3,
        },
    });
    expect(res.status(), await res.text()).toBe(201);
}
