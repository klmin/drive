import type { APIRequestContext, Page } from '@playwright/test';
import { expect, test as base, unique } from './app';
import { BASE_URL } from '../../../playwright.config';

/** docker-compose.local.yml 의 keycloak(sso 프로필) */
const KEYCLOAK_URL = process.env.E2E_KEYCLOAK_URL ?? 'http://localhost:8180';
const PASSWORD = 'Keycloak!2026';

type Realm = {
    issuer: string;
    client: { clientId: string; clientSecret: string };
    idToken: (email: string) => Promise<string>;
};

async function requestToken(request: APIRequestContext, issuer: string, form: object) {
    const res = await request.post(`${issuer}/protocol/openid-connect/token`, {
        form: { grant_type: 'password', ...form },
    });
    expect(res.ok(), await res.text()).toBe(true);
    return res.json();
}

/** 관리자 토큰은 1분이면 만료되고 만든 뒤 생긴 realm 의 권한이 없어 부를 때마다 받는다 */
async function adminHeaders(request: APIRequestContext) {
    const { access_token } = await requestToken(request, `${KEYCLOAK_URL}/realms/master`, {
        client_id: 'admin-cli',
        username: 'admin',
        password: 'admin',
    });
    return { Authorization: `Bearer ${access_token}` };
}

async function createRealm(
    request: APIRequestContext,
    realm: string,
    emails: string[]
): Promise<Realm> {
    const client = { clientId: 'stowbase-e2e', clientSecret: 'e2e-secret' };
    const issuer = `${KEYCLOAK_URL}/realms/${realm}`;
    const res = await request.post(`${KEYCLOAK_URL}/admin/realms`, {
        headers: await adminHeaders(request),
        data: {
            realm,
            enabled: true,
            clients: [
                {
                    clientId: client.clientId,
                    secret: client.clientSecret,
                    directAccessGrantsEnabled: true,
                    redirectUris: [`${BASE_URL}/*`],
                },
            ],
            users: emails.map(email => ({
                username: email,
                email,
                emailVerified: true,
                enabled: true,
                firstName: 'E2E',
                lastName: 'User',
                credentials: [{ type: 'password', value: PASSWORD }],
            })),
        },
    });
    expect(res.status(), await res.text()).toBe(201);
    return {
        issuer,
        client,
        idToken: async email => {
            const token = await requestToken(request, issuer, {
                client_id: client.clientId,
                client_secret: client.clientSecret,
                username: email,
                password: PASSWORD,
                scope: 'openid email',
            });
            return token.id_token;
        },
    };
}

/** `createRealm(이메일…)` 은 그 사용자들이 있는 realm 을 만들고 테스트가 끝나면 지운다. 키클록이 꺼져 있으면 건너뛴다 */
export const test = base.extend<{ createRealm: (...emails: string[]) => Promise<Realm> }>({
    createRealm: async ({ request }, provide, testInfo) => {
        const up = await request.get(`${KEYCLOAK_URL}/realms/master`).catch(() => null);
        testInfo.skip(!up?.ok(), '키클록이 꺼져 있다 — bash tests/e2e/stack.sh sso');
        const realms: string[] = [];
        await provide((...emails) => {
            const realm = unique('e2e');
            realms.push(realm);
            return createRealm(request, realm, emails);
        });
        for (const realm of realms) {
            const res = await request.delete(`${KEYCLOAK_URL}/admin/realms/${realm}`, {
                headers: await adminHeaders(request),
            });
            // 만들기가 실패했으면 404. soft 라 하나가 실패해도 나머지를 지운다
            expect.soft([204, 404], `realm ${realm} 삭제`).toContain(res.status());
        }
    },
});

/** 키클록 로그인 화면을 채운다 */
export async function keycloakLogin(page: Page, email: string, password = PASSWORD) {
    await page.locator('#username').fill(email);
    await page.locator('#password').fill(password);
    await page.locator('#kc-login').click();
}
