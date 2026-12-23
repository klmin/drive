import { expect } from './support/app';
import { keycloakLogin, test } from './support/keycloak';
import {
    createOrgLink,
    enableMfa,
    setupMfa,
    ssoLogin,
    submitOtp,
    tenantWithUser,
    useSso,
} from './support/signIn';
import { BASE_URL } from '../../playwright.config';

test.use({ permissions: ['clipboard-read', 'clipboard-write'] });

test('키클록 OIDC — 로그인·MFA 뒤 원래 링크를 연다', async ({ page, context, createRealm }) => {
    test.slow();
    const { prefix, admin, user } = await tenantWithUser('kc-oidc');
    const { issuer, client } = await createRealm(user);
    await useSso(admin, { type: 'oidc', issuerUrl: issuer, ...client });

    await page.goto(`${prefix}/login/`);
    await ssoLogin(page);
    await keycloakLogin(page, user);
    await expect(page).toHaveURL(new RegExp(`${prefix}/home`));
    const { link, text } = await createOrgLink(page, prefix);

    // 키클록에서 비밀번호를 틀려도 이어진다
    await context.clearCookies();
    await page.goto(link);
    await ssoLogin(page);
    await keycloakLogin(page, user, 'wrong');
    await keycloakLogin(page, user);
    await expect(page.getByText(text)).toBeVisible();

    // 키클록에 로그인돼 있으면 묻지 않고 바로 돌아온다
    const keycloakSession = (await context.cookies()).filter(c => c.path.startsWith('/realms/'));
    await context.clearCookies();
    await context.addCookies(keycloakSession);
    await page.goto(link);
    await ssoLogin(page);
    await expect(page.getByText(text)).toBeVisible();

    await enableMfa(admin);
    await context.clearCookies();
    await page.goto(link);
    await ssoLogin(page);
    const secret = await setupMfa(page, prefix, () => keycloakLogin(page, user));
    await expect(page.getByText(text)).toBeVisible();

    await context.clearCookies();
    await page.goto(link);
    await ssoLogin(page);
    await keycloakLogin(page, user);
    await expect(page).toHaveURL(new RegExp(`${prefix}/mfa/verify`));
    await submitOtp(page, secret, Date.now() + 30_000);
    await expect(page.getByText(text)).toBeVisible();
});

test('키클록 OIDC — 드라이브에 없는 계정은 로그인하지 못한다', async ({ page, createRealm }) => {
    const { prefix, admin } = await tenantWithUser('kc-deny');
    const stranger = 'stranger@keycloak.test';
    const { issuer, client } = await createRealm(stranger);
    await useSso(admin, { type: 'oidc', issuerUrl: issuer, ...client });

    await page.goto(`${prefix}/login/`);
    await ssoLogin(page);
    await keycloakLogin(page, stranger);
    await expect(
        page.getByText('등록되지 않은 계정입니다. 회사 관리자에게 문의하세요.')
    ).toBeVisible();
    await expect(page).toHaveURL(new RegExp(`${prefix}/login/?(\\?|$)`));
});

test('키클록 JWT — JWKS 로 검증하고, 포털이 새 탭으로 열어도 원래 링크를 연다', async ({
    page,
    context,
    createRealm,
}) => {
    const { prefix, admin, user } = await tenantWithUser('kc-jwt');
    const { issuer, client, idToken } = await createRealm(user);
    const portal = 'http://portal.test/';
    await context.route(portal, async route =>
        route.fulfill({
            contentType: 'text/html; charset=utf-8',
            body: `<a target="_blank" href="${BASE_URL}${prefix}/sso/jwt/?t=${await idToken(user)}">드라이브 열기</a>`,
        })
    );
    await useSso(admin, {
        type: 'jwt',
        issuer,
        audience: client.clientId,
        keySourceType: 'jwks',
        jwksUri: `${issuer}/protocol/openid-connect/certs`,
        errorRedirectUrl: portal,
    });
    const openDrive = async () => {
        const open = page.getByRole('link', { name: '드라이브 열기' });
        await expect(open).toBeVisible({ timeout: 20_000 });
        const opened = context.waitForEvent('page');
        await open.click();
        return opened;
    };

    // 서명만 바꾼 토큰은 거절한다
    const [head, payload, signature] = (await idToken(user)).split('.');
    const forged = [head, payload, (signature[0] === 'A' ? 'B' : 'A') + signature.slice(1)];
    const login = page.waitForResponse(/\/auth\/sso\/jwt$/);
    await page.goto(`${prefix}/sso/jwt/?t=${forged.join('.')}`);
    expect((await (await login).json()).errorCode).toBe('SSO_014');
    await expect(page).toHaveURL(/\/login\/error/);

    await page.goto(portal);
    const home = await openDrive();
    await expect(home).toHaveURL(new RegExp(`${prefix}/home`));
    const { link, text } = await createOrgLink(home, prefix);

    await context.clearCookies();
    await page.goto(link);
    const drive = await openDrive();
    await expect(drive.getByText(text)).toBeVisible();
});
