import type { APIRequestContext, Page } from '@playwright/test';
import { expect, test } from './support/app';
import { CLIENT_ID, startIdp } from './support/idp';
import { createOrgLink, enableMfa, setupMfa, submitOtp, tenantWithUser } from './support/signIn';
import { BASE_URL } from '../../playwright.config';

test.use({ permissions: ['clipboard-read', 'clipboard-write'] });

async function useSso(
    admin: APIRequestContext,
    config: { type: 'oidc' | 'jwt'; [key: string]: string }
) {
    const res = await admin.patch('admins/login-settings', {
        data: {
            loginType: config.type,
            providers: [{ displayName: 'E2E IdP', status: 'ACTIVE', config }],
        },
    });
    expect(res.ok(), await res.text()).toBe(true);
}

const ssoLogin = (page: Page) => page.getByRole('button', { name: '회사 계정으로 로그인' }).click();

test('OIDC — 취소하거나 MFA 를 거쳐도 로그인하면 원래 링크를 연다', async ({ page, context }) => {
    const { prefix, admin, user } = await tenantWithUser('oidc');
    const idp = await startIdp(user);
    await useSso(admin, {
        type: 'oidc',
        issuerUrl: idp.issuer,
        clientId: CLIENT_ID,
        clientSecret: 'e2e-secret',
    });

    // 돌아갈 곳이 없으면 첫 화면
    await page.goto(`${prefix}/login/`);
    await ssoLogin(page);
    await expect(page).toHaveURL(new RegExp(`${prefix}/home`));
    const { link, text } = await createOrgLink(page, prefix);

    await context.clearCookies();
    await page.goto(link);
    await expect(page).toHaveURL(/\/login\/?\?redirect=/);
    idp.state.deny = true;
    await ssoLogin(page);
    await expect(page.getByText('회사 계정 로그인이 완료되지 않았습니다')).toBeVisible();
    await expect(page).toHaveURL(/\/login\/?\?redirect=/);
    idp.state.deny = false;

    // SSO 시작이 실패해 안내 화면을 거쳐 돌아와도, 그만둔 MCP 연동이 남아 있어도 이어진다
    await page.route(/\/auth\/sso\/\d+\/login$/, route => route.fulfill({ status: 429 }), {
        times: 1,
    });
    await page.evaluate(() => sessionStorage.setItem('oauth2LoginPending', '1'));
    await ssoLogin(page);
    await expect(page).toHaveURL(/\/login\/error/);
    await expect(page).toHaveURL(/\/login\/?\?redirect=/, { timeout: 10_000 });
    await ssoLogin(page);
    await expect(page.getByText(text)).toBeVisible();

    await enableMfa(admin);
    await context.clearCookies();
    await page.goto(link);
    await expect(page).toHaveURL(/\/login\/?\?redirect=/);
    await setupMfa(page, prefix, () => ssoLogin(page));
    await expect(page.getByText(text)).toBeVisible();
    idp.close();
});

test('JWT — 외부 포털(새 탭 포함)에서 로그인하고 돌아오면 원래 링크를 연다', async ({
    page,
    context,
}) => {
    test.slow(); // 안내 화면이 5초씩 세 번 뜬다
    const { prefix, admin, user } = await tenantWithUser('jwt');
    const idp = await startIdp(user);
    idp.state.jwtLoginUrl = `${BASE_URL}${prefix}/sso/jwt/`;
    await useSso(admin, {
        type: 'jwt',
        issuer: idp.issuer,
        audience: CLIENT_ID,
        keySourceType: 'public_key',
        publicKey: idp.publicKey,
        errorRedirectUrl: `${idp.issuer}/portal`,
    });

    await page.goto(`${idp.issuer}/portal`);
    await expect(page).toHaveURL(new RegExp(`${prefix}/home`));
    const { link, text } = await createOrgLink(page, prefix);

    // 비로그인이면 안내 화면을 거쳐 포털로 가고, 포털이 로그인시켜 돌려보낸다
    await context.clearCookies();
    await page.goto(link);
    await expect(page).toHaveURL(/\/login\/error/);
    await expect(page.getByText(text)).toBeVisible({ timeout: 20_000 });

    // 포털이 새 탭으로 열어도 이어진다
    const openPortal = async () => {
        await context.clearCookies();
        await page.goto(link);
        await expect(page.getByRole('link', { name: '드라이브 열기' })).toBeVisible({
            timeout: 20_000,
        });
    };
    const openInNewTab = async () => {
        const opened = context.waitForEvent('page');
        await page.getByRole('link', { name: '드라이브 열기' }).click();
        return opened;
    };
    idp.state.newTab = true;
    await openPortal();
    const tab = await openInNewTab();
    await expect(tab.getByText(text)).toBeVisible();
    await tab.close();

    // 새 탭이 쓴 경로는 원래 탭에서도 다시 쓰지 않는다
    await enableMfa(admin);
    await context.clearCookies();
    idp.state.newTab = false;
    const visited: string[] = [];
    page.on('framenavigated', frame => visited.push(new URL(frame.url()).pathname));
    const secret = await setupMfa(page, prefix, async () => {
        await page.goto(`${idp.issuer}/portal`);
    });
    // 파일 링크도 끝에는 /home 이 되므로 링크 화면을 거쳤는지 본다
    await expect(page).toHaveURL(new RegExp(`${prefix}/home`));
    expect(visited.filter(path => path.startsWith(`${prefix}/s/`))).toEqual([]);

    idp.state.newTab = true;
    await openPortal();
    // MFA 를 그만두고 포털에서 다시 열어도 이어진다
    const abandoned = await openInNewTab();
    await expect(abandoned).toHaveURL(new RegExp(`${prefix}/mfa/verify`));
    await abandoned.close();
    const mfaTab = await openInNewTab();
    await expect(mfaTab).toHaveURL(new RegExp(`${prefix}/mfa/verify`));
    await submitOtp(mfaTab, secret, Date.now() + 30_000);
    await expect(mfaTab.getByText(text)).toBeVisible();
    idp.close();
});
