import { once } from 'node:events';
import { createServer } from 'node:http';
import type { AddressInfo } from 'node:net';
import { createHash, randomBytes } from 'node:crypto';
import { expect, fillLogin, test } from './support/app';
import { createOrgLink, enableMfa, setupMfa, submitOtp, tenantWithUser } from './support/signIn';
import { accounts, PASSWORD, stateOf } from './support/accounts';

test('MFA — 처음 로그인하면 등록하고 다음부터 인증 번호를 물으며, 끝나면 원래 링크를 연다', async ({
    page,
    context,
}) => {
    await context.grantPermissions(['clipboard-read', 'clipboard-write']);
    const { prefix, admin, user } = await tenantWithUser('mfa');
    await page.goto(`${prefix}/login/`);
    await fillLogin(page, user, PASSWORD);
    await expect(page).toHaveURL(new RegExp(`${prefix}/home`));
    const { link, text } = await createOrgLink(page, prefix);
    await enableMfa(admin);

    await context.clearCookies();
    await page.goto(link);
    await expect(page).toHaveURL(/\/login\/?\?redirect=/);
    const secret = await setupMfa(page, prefix, () => fillLogin(page, user, PASSWORD));
    await expect(page.getByText(text)).toBeVisible();

    await context.clearCookies();
    await page.goto(link);
    await expect(page).toHaveURL(/\/login\/?\?redirect=/);
    await fillLogin(page, user, PASSWORD);
    await expect(page).toHaveURL(new RegExp(`${prefix}/mfa/verify`));
    // 같은 30초 구간의 번호는 다시 못 쓸 수 있어 다음 구간 번호를 쓴다(서버는 앞뒤 한 구간을 받는다)
    await submitOtp(page, secret, Date.now() + 30_000);
    await expect(page.getByText(text)).toBeVisible();
});

test('MCP OAuth — 연동 로그인과 동의를 거쳐 code 를 받는다', async ({ page, request }) => {
    const callback = createServer((_, res) => res.end('callback')).listen(0, '127.0.0.1');
    await once(callback, 'listening');
    const redirectUri = `http://127.0.0.1:${(callback.address() as AddressInfo).port}/callback`;
    const registered = await request.post('/connect/register', {
        data: {
            client_name: 'E2E 클라이언트',
            redirect_uris: [redirectUri],
            grant_types: ['authorization_code', 'refresh_token'],
            response_types: ['code'],
            token_endpoint_auth_method: 'none',
        },
    });
    expect(registered.ok(), await registered.text()).toBe(true);
    const client = await registered.json();
    const metadata = await request
        .get('/.well-known/oauth-protected-resource/mcp')
        .then(r => r.json());
    const verifier = randomBytes(32).toString('base64url');
    const query = new URLSearchParams({
        response_type: 'code',
        client_id: client.client_id,
        redirect_uri: redirectUri,
        scope: client.scope ?? metadata.scopes_supported.join(' '),
        state: 'e2e-state',
        code_challenge: createHash('sha256').update(verifier).digest('base64url'),
        code_challenge_method: 'S256',
        resource: metadata.resource,
    });

    await page.goto(`/oauth2/authorize?${query}`);
    await expect(page).toHaveURL(/\/oauth2-login/);
    await fillLogin(page, accounts.bob.id, PASSWORD);
    await expect(page).toHaveURL(/\/oauth2-consent/);
    await expect(page.getByText('E2E 클라이언트').first()).toBeVisible();
    await page.getByRole('button', { name: /허용|동의|승인/ }).click();
    await expect(page).toHaveURL(/127\.0\.0\.1:\d+\/callback\?.*code=/);
    expect(new URL(page.url()).searchParams.get('state')).toBe('e2e-state');
    callback.close();
});

test('비로그인 전용·오류 화면', async ({ page }) => {
    for (const [path, text, title] of [
        ['/login/error/', '로그인에 실패했습니다', '로그인 실패 - Stowbase'],
        ['/login/api-key/', '인증에 실패했습니다', 'Stowbase'],
        ['/admin/login/api-key/', '인증에 실패했습니다', 'Admin Portal - Stowbase'],
        ['/error-page/share/', '링크에 접근할 수 없습니다', '링크 접근 불가 - Stowbase'],
        ['/error-page/', '페이지를 찾을 수 없습니다.', '페이지를 찾을 수 없음 - Stowbase'],
    ]) {
        await page.goto(path);
        await expect(page.getByText(text)).toBeVisible();
        await expect(page).toHaveTitle(title);
    }
    await page.goto('/admin/auth/entry/');
    await expect(page).toHaveURL(/\/admin\/login/);
});

test.describe('미리보기 딥링크·어시스턴트', () => {
    test.use({ storageState: stateOf('alice') });
    test('열린다', async ({ page }) => {
        await page.goto('/assistant/');
        await expect(page.getByRole('heading', { name: 'AI 어시스턴트' })).toBeVisible();
        await page.goto('/preview/');
        await expect(page).toHaveURL(/\/home/);
    });
});
