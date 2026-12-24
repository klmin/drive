import { once } from 'node:events';
import { createServer } from 'node:http';
import type { AddressInfo } from 'node:net';
import { expect, fillLogin, newButton, test } from './support/app';
import { adminLogin, tenantWithUser } from './support/signIn';
import { PASSWORD } from './support/accounts';
import type { Page } from '@playwright/test';

/** developers 처럼 Stowbase 를 iframe 으로 띄우고, 준비 신호를 받으면 API Key 를 넘기는 부모 창 */
async function openEmbedded(page: Page, entry: string, apiKey: string) {
    const parent = createServer((_, res) => {
        res.setHeader('Content-Type', 'text/html');
        res.end(`<iframe src="${entry}" style="width:1300px;height:800px"></iframe><script>
            addEventListener('message', e => {
                if (e.data?.type === 'stowbase:ready')
                    e.source.postMessage({ type: 'stowbase:api-key', apiKey: ${JSON.stringify(apiKey)}, prefix: '' }, e.origin);
            });
        </script>`);
    }).listen(0, 'localhost');
    await once(parent, 'listening');
    // 로그인된 화면이 남아 있으면 쿠키를 지운 뒤 401 을 받고 창 전체를 로그인 화면으로 옮긴다
    await page.goto('about:blank');
    await page.context().clearCookies();
    await page.goto(`http://localhost:${(parent.address() as AddressInfo).port}/`);
    return { drive: page.frameLocator('iframe'), close: () => parent.close() };
}

/** 화면에서 API Key 를 만들고 한 번만 보이는 값을 돌려준다 */
async function createKey(page: Page, api: string, scope?: string): Promise<string> {
    await page.getByRole('button', { name: 'API Key 생성' }).click();
    const dialog = page.getByRole('dialog');
    await dialog.getByPlaceholder('Key 이름을 입력하세요.').fill('E2E');
    await dialog.getByPlaceholder('사용 용도를 입력하세요.').fill('iframe 진입');
    if (scope) await dialog.getByText(scope, { exact: true }).click();
    const created = page.waitForResponse(
        r => r.url().endsWith(api) && r.request().method() === 'POST'
    );
    await dialog.getByRole('button', { name: '생성', exact: true }).click();
    return (await (await created).json()).data.apiKey;
}

test('developers — 사용자 API Key 로 iframe 에서 드라이브를 연다', async ({ page }) => {
    const { prefix, user } = await tenantWithUser('dev-user');
    await page.goto(`${prefix}/login/`);
    await fillLogin(page, user, PASSWORD);
    await expect(page).toHaveURL(new RegExp(`${prefix}/home`));
    await page.goto(`${prefix}/setting/?menu=general`);
    const key = await createKey(page, 'users/api-keys', '전체 권한');
    const { drive, close } = await openEmbedded(
        page,
        `${prefix}/login/api-key/?redirect=/drive`,
        key
    );
    await expect(newButton(drive)).toBeVisible();
    await expect(drive.getByRole('navigation').getByText('휴지통', { exact: true })).toBeVisible();
    close();
});

test('developers — 관리자 API Key 로 관리자 화면을 연다', async ({ page }) => {
    const { prefix, user } = await tenantWithUser('dev-admin');
    await adminLogin(page, prefix, 'security/api-keys');
    const key = await createKey(page, 'admins/api-keys');
    const { drive, close } = await openEmbedded(
        page,
        `${prefix}/admin/login/api-key/?redirect=/admin/accounts/users`,
        key
    );
    await expect(drive.getByText(user)).toBeVisible();
    close();
});

test('developers — 틀린 API Key 는 안내하고 들이지 않는다', async ({ page, baseURL }) => {
    // 키가 전달되지 않아도 같은 안내가 뜬다 — 서버가 이 키를 거절했는지 함께 본다
    const rejected = page.waitForResponse(
        r => r.status() === 401 && r.request().headers().authorization === 'Bearer wrong-key'
    );
    const { drive, close } = await openEmbedded(page, `${baseURL}/login/api-key/`, 'wrong-key');
    await rejected;
    await expect(drive.getByText('인증', { exact: false }).first()).toBeVisible();
    close();
});
