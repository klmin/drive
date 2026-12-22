import {
    confirmDialog,
    createFolder,
    expect,
    fillLogin,
    openWorkspace,
    row,
    rowMenu,
    test,
    textFile,
    unique,
    upload,
} from './support/app';
import type { Page } from '@playwright/test';
import { accounts, PASSWORD, stateOf } from './support/accounts';

test.use({ storageState: stateOf('alice'), permissions: ['clipboard-read', 'clipboard-write'] });

async function openShare(page: Page, name: string) {
    await rowMenu(page, name, /^공유/);
    return page.getByRole('dialog');
}

/** 일반 접근 권한을 바꾸고 링크를 복사한다 */
async function copyLink(page: Page, name: string, access: RegExp): Promise<string> {
    const dialog = await openShare(page, name);
    await dialog.getByRole('button', { name: '제한됨' }).click();
    await page.getByRole('menuitem', { name: access }).click();
    await confirmDialog(page);
    await openShare(page, name);
    // 클립보드는 브라우저 전체가 함께 쓴다 — 앞 테스트의 링크를 읽지 않게 비운다
    await page.evaluate(() => navigator.clipboard.writeText(''));
    await dialog.getByRole('button', { name: '링크 복사' }).click();
    await expect.poll(() => page.evaluate(() => navigator.clipboard.readText())).toContain('/s');
    return page.evaluate(() => navigator.clipboard.readText());
}

test('사용자를 지정해 공유하면 상대의 공유 문서함에 보인다', async ({ page, openAs }) => {
    const name = `${unique('shared')}.txt`;
    await openWorkspace(page);
    await upload(page, textFile(name, '함께 봐요'));
    const dialog = await openShare(page, name);
    await dialog.getByRole('textbox').fill('bob');
    await page.getByText(accounts.bob.id).click();
    await confirmDialog(page);

    const bob = await openAs('bob');
    await bob.goto('/shared/');
    await expect(row(bob, name)).toBeVisible();
    await row(bob, name).dblclick();
    await expect(bob.getByText('함께 봐요')).toBeVisible();
});

test('조직 링크는 로그인한 구성원만 열고, 비로그인은 로그인 뒤 이어서 연다', async ({
    page,
    openAs,
}) => {
    const name = `${unique('org')}.txt`;
    await openWorkspace(page);
    await upload(page, textFile(name, '조직 문서'));
    const link = await copyLink(page, name, /조직 내부 공개/);

    const bob = await openAs('bob');
    await bob.goto(link);
    await expect(bob.getByText('조직 문서')).toBeVisible();

    // 비로그인이면 로그인으로 보내고, 로그인하면 원래 링크를 연다
    const guest = await openAs(null);
    await guest.goto(link);
    await expect(guest).toHaveURL(/\/login\/?\?redirect=/);
    await expect(guest.getByText('조직 문서')).toBeHidden();
    await fillLogin(guest, accounts.bob.id, PASSWORD);
    await expect(guest.getByText('조직 문서')).toBeVisible();

    // 브라우저를 닫았다 열어 로그인 표시 쿠키만 사라진 상태(서버 쿠키는 남음)도 로그인 뒤 링크로 돌아온다
    await guest.context().clearCookies({ name: 'driveRoleType_user' });
    await guest.goto(link);
    await expect(guest).toHaveURL(/\/login\/?\?redirect=/);
    await fillLogin(guest, accounts.bob.id, PASSWORD);
    await expect(guest.getByText('조직 문서')).toBeVisible();
});

test('전체 공개 링크는 로그인 없이 파일을 본다', async ({ page, openAs }) => {
    const name = `${unique('public')}.txt`;
    await openWorkspace(page);
    await upload(page, textFile(name, '누구나 보는 문서'));
    const link = await copyLink(page, name, /전체 공개/);

    const guest = await openAs(null);
    await guest.goto(link);
    await expect(guest).toHaveURL(/\/s\/preview/);
    await expect(guest.getByText('누구나 보는 문서')).toBeVisible();
});

test('전체 공개 폴더를 로그인 없이 연다', async ({ page, openAs }) => {
    const folder = unique('open');
    const workspace = await openWorkspace(page);
    await createFolder(page, folder);
    await row(page, folder).dblclick();
    await expect(row(page, folder)).toBeHidden();
    await upload(page, textFile('안쪽.txt', '폴더 안'));
    await page.goto(workspace);
    const link = await copyLink(page, folder, /전체 공개/);

    const guest = await openAs(null);
    await guest.goto(link);
    await expect(guest).toHaveURL(/\/s\/folder/);
    await expect(guest.getByText('안쪽.txt')).toBeVisible();
});

test('없는 링크는 공유 오류 화면', async ({ openAs, problems }) => {
    const guest = await openAs(null);
    await guest.goto('/s/?t=no-such-token');
    await expect(guest.getByText('링크에 접근할 수 없습니다')).toBeVisible();
    problems.length = 0; // 없는 링크의 404
});
