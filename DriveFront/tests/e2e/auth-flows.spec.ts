import { once } from 'node:events';
import { createServer } from 'node:http';
import type { AddressInfo } from 'node:net';
import { createHash, createHmac, randomBytes } from 'node:crypto';
import { expect, fillLogin, test, unique } from './support/app';
import { apiLogin, apiLoginAs, createTenant } from './support/api';
import { accounts, PASSWORD, stateOf } from './support/accounts';

/** RFC 6238(SHA-1·6자리·30초) */
function totp(secret: string, now = Date.now()): string {
    const bits = [...secret.replace(/=+$/, '')]
        .map(c => 'ABCDEFGHIJKLMNOPQRSTUVWXYZ234567'.indexOf(c).toString(2).padStart(5, '0'))
        .join('');
    const key = Buffer.from((bits.match(/.{8}/g) ?? []).map(b => parseInt(b, 2)));
    const counter = Buffer.alloc(8);
    counter.writeBigUInt64BE(BigInt(Math.floor(now / 30_000)));
    const mac = createHmac('sha1', key).update(counter).digest();
    const code = mac.readUInt32BE(mac[19] & 0xf) & 0x7fffffff;
    return String(code % 1_000_000).padStart(6, '0');
}

test('MFA — 처음 로그인하면 등록하고, 다음부터 인증 번호를 묻는다', async ({ page }) => {
    // MFA 는 테넌트 단위로 켜지므로 다른 테스트와 섞이지 않게 테넌트를 따로 만든다
    const slug = unique('mfa');
    const adminId = `admin@${slug}.test`;
    await createTenant(await apiLogin('superAdmin'), slug, adminId);
    const admin = await apiLoginAs('ADMIN', adminId, slug);
    const user = `user@${slug}.test`;
    const created = await admin.post('admins/users', {
        multipart: { ui: user, encPwd: PASSWORD, un: 'Mfa', roles: 'USER', tq: '1048576' },
    });
    expect(created.status(), await created.text()).toBe(201);
    const enabled = await admin.put('admins/system-config/mfa-status', { data: { enabled: true } });
    expect(enabled.ok(), await enabled.text()).toBe(true);

    const setup = page.waitForResponse(/\/auth\/mfa\/setup$/);
    await page.goto(`/t/${slug}/login/`);
    await fillLogin(page, user, PASSWORD);
    await expect(page).toHaveURL(new RegExp(`/t/${slug}/mfa/setup`));
    const { otpAuthUri } = (await (await setup).json()).data;
    const secret = new URL(otpAuthUri).searchParams.get('secret') ?? '';
    await page.getByRole('textbox').fill(totp(secret));
    await page.getByRole('button', { name: '로그인', exact: true }).click();
    await expect(page).toHaveURL(new RegExp(`/t/${slug}/home`));

    await page.context().clearCookies();
    await page.goto(`/t/${slug}/login/`);
    await fillLogin(page, user, PASSWORD);
    await expect(page).toHaveURL(new RegExp(`/t/${slug}/mfa/verify`));
    // 같은 30초 구간의 번호는 다시 못 쓸 수 있어 다음 구간 번호를 쓴다(서버는 앞뒤 한 구간을 받는다)
    await page.getByRole('textbox').fill(totp(secret, Date.now() + 30_000));
    await page.getByRole('button', { name: '로그인', exact: true }).click();
    await expect(page).toHaveURL(new RegExp(`/t/${slug}/home`));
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
    for (const [path, text] of [
        ['/login/error/', '로그인에 실패했습니다'],
        ['/login/api-key/', '인증에 실패했습니다'],
        ['/admin/login/api-key/', '인증에 실패했습니다'],
        ['/error-page/share/', '링크에 접근할 수 없습니다'],
    ]) {
        await page.goto(path);
        await expect(page.getByText(text)).toBeVisible();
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
