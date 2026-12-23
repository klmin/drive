import { confirmDialog, expect, fillLogin, login, test } from './support/app';
import { accounts, PASSWORD, TENANT, tenantBase } from './support/accounts';
import { createOrgLink } from './support/signIn';

test('첫 화면은 로그인으로 보낸다', async ({ page }) => {
    await page.goto('/');
    await expect(page).toHaveURL(/\/login\/?$/);
    await expect(page.getByRole('button', { name: '로그인', exact: true })).toBeVisible();
    await expect(page).toHaveTitle(/.+/);
});

test('틀린 비밀번호는 안내하고 머문다', async ({ page }) => {
    await page.goto('/login/');
    await fillLogin(page, 'nobody@e2e.test', 'Wrong!Pass1');
    await expect(page.getByText('아이디 또는 비밀번호를 확인해 주세요.')).toBeVisible();
    await expect(page).toHaveURL(/\/login/);
});

test('비로그인으로 보호 화면에 들어가면 로그인 후 쓸 수 있다', async ({ page }) => {
    await page.goto('/drive/');
    await expect(page).toHaveURL(/\/login/);
    await fillLogin(page, accounts.bob.id, PASSWORD);
    await expect(page).not.toHaveURL(/\/login/);
    await expect(page.getByRole('button', { name: 'New' })).toBeVisible();
});

test('redirect 로 돌아가고 외부 주소는 무시한다', async ({ page }) => {
    await page.goto('/login/?redirect=%2Fstarred');
    await fillLogin(page, accounts.bob.id, PASSWORD);
    await expect(page).toHaveURL(/\/starred\/?$/);

    await page.context().clearCookies();
    await page.goto('/login/?redirect=https%3A%2F%2Fevil.example.com');
    await fillLogin(page, accounts.bob.id, PASSWORD);
    await expect(page).toHaveURL(/localhost:\d+\/home\/?$/);
});

test('로그아웃하면 보호 화면을 볼 수 없다', async ({ page }) => {
    await login(page, 'bob');
    await page.getByRole('banner').getByText('Bob').click();
    await page.getByRole('menuitem', { name: '로그아웃' }).click();
    await confirmDialog(page);
    await expect(page).toHaveURL(/\/login/);
    await page.goto('/drive/');
    await expect(page).toHaveURL(/\/login/);
});

test('없는 주소는 오류 화면으로 보낸다', async ({ page, problems }) => {
    await page.goto('/no-such-page/');
    await expect(page).toHaveURL(/\/error-page/);
    await expect(page.getByText('페이지를 찾을 수 없습니다.')).toBeVisible();
    problems.length = 0; // 없는 문서의 404
});

test.describe('다른 테넌트 주소', () => {
    const acme = tenantBase(TENANT);

    test('주소를 지키며 로그인·이동한다', async ({ page }) => {
        await page.goto(acme);
        await expect(page).toHaveURL(new RegExp(`^${acme}/login/?$`));
        await fillLogin(page, accounts.acmeUser.id, PASSWORD);
        await expect(page).toHaveURL(new RegExp(`^${acme}/home/?$`));
        await page.getByRole('navigation').getByText('중요 문서함').click();
        await expect(page).toHaveURL(new RegExp(`^${acme}/starred/?$`));
        await page.reload();
        await expect(page).toHaveURL(new RegExp(`^${acme}/starred/?$`));
    });

    test('로그인해 둔 다른 테넌트의 쿠키는 통하지 않는다', async ({ openAs }) => {
        const page = await openAs('alice');
        await page.goto(`${acme}/drive/`);
        await expect(page).toHaveURL(new RegExp(`^${acme}/(login|error-page)`));
        await expect(page.getByRole('button', { name: 'New' })).toBeHidden();
    });

    test('다른 테넌트의 계정으로는 로그인할 수 없다', async ({ page }) => {
        await page.goto(`${acme}/login/`);
        await fillLogin(page, accounts.alice.id, PASSWORD);
        await expect(page.getByText('아이디 또는 비밀번호를 확인해 주세요.')).toBeVisible();
    });

    test('복사한 링크는 같은 테넌트 주소를 쓰고, 로그인을 거쳐 원래 링크로 돌아온다', async ({
        openAs,
    }) => {
        const owner = await openAs('acmeUser');
        await owner.context().grantPermissions(['clipboard-read', 'clipboard-write']);
        const { link, text } = await createOrgLink(owner, acme);
        expect(link).toMatch(new RegExp(`^${acme}/`));

        const guest = await openAs(null);
        await guest.goto(link);
        await expect(guest).toHaveURL(new RegExp(`^${acme}/login`));
        await fillLogin(guest, accounts.acmeUser.id, PASSWORD);
        await expect(guest.getByText(text)).toBeVisible();
    });
});
