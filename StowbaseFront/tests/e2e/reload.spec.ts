import { expect, test } from './support/app';
import { stateOf } from './support/accounts';

test.use({ storageState: stateOf('alice') });

const TRASH_FILE = /_next\/static\/trash-.*\.js/;

test('배포로 옛 화면 파일이 없어지면 새로 읽어 연다', async ({ page, problems }) => {
    await page.goto('/home/');
    const menu = page.getByRole('navigation').getByText('휴지통', { exact: true });
    await menu.waitFor();

    await page.route(TRASH_FILE, route => route.fulfill({ status: 404 }), { times: 1 });
    await menu.click();

    await expect(page).toHaveTitle('휴지통 - Stowbase');
    problems.length = 0; // 일부러 낸 404
});

test('화면 파일을 계속 못 받으면 한 번만 새로 읽고 오류를 보인다', async ({ page, problems }) => {
    await page.goto('/home/');
    const menu = page.getByRole('navigation').getByText('휴지통', { exact: true });
    await menu.waitFor();

    let loads = 0;
    page.on('load', () => loads++);
    await page.route(TRASH_FILE, route => route.fulfill({ status: 404 }));
    await menu.click();

    await expect(page.getByText('Application error')).toBeVisible();
    await page.waitForTimeout(1000);
    expect(loads).toBe(1);
    problems.length = 0; // 일부러 낸 404
});
