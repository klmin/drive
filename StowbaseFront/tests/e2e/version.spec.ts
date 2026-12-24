import {
    expect,
    newButton,
    openWorkspace,
    row,
    rowMenu,
    test,
    textFile,
    unique,
    upload,
    type UploadFile,
} from './support/app';
import type { Page } from '@playwright/test';
import { stateOf } from './support/accounts';

test.use({ storageState: stateOf('alice') });

/** 같은 이름으로 올려 새 버전으로 바꾼다 */
async function replaceFile(page: Page, file: UploadFile) {
    await newButton(page).click();
    const chooser = page.waitForEvent('filechooser');
    await page.getByRole('menuitem', { name: '파일 업로드' }).click();
    await (await chooser).setFiles(file);
    await page.getByRole('button', { name: '기존 파일 대체' }).click();
    await expect(page.getByText('1개 중 1개 업로드 완료')).toBeVisible({ timeout: 30_000 });
    await page.getByRole('img', { name: '닫기' }).click();
}

test('버전 비교 — 바뀐 글만 색으로 보이고, 고른 버전에 따라 다시 비교한다', async ({ page }) => {
    await openWorkspace(page);
    const name = `${unique('contract')}.txt`;
    await upload(page, textFile(name, '제1조 목적\n계약 금액은 100만원으로 한다.\n제3조 기타'));
    await replaceFile(
        page,
        textFile(name, '제1조 목적\n계약 금액은 200만원으로 한다.\n제3조 기타')
    );
    await replaceFile(
        page,
        textFile(name, '제1조  목적\n\n계약 금액은 200만원으로 한다.\n제3조 기타')
    );

    await rowMenu(page, name, '버전 기록');
    await row(page, '버전 1').hover();
    await page.getByRole('button', { name: '현재 버전과 비교' }).click();

    const dialog = page.getByRole('dialog').filter({ hasText: '버전 비교' });
    await expect(dialog.locator('del')).toHaveText('100만원으로');
    await expect(dialog.locator('ins')).toHaveText('200만원으로');

    // 버전 2 와 현재 버전은 띄어쓰기만 다르다
    await dialog.getByLabel('앞 버전').click();
    await page.getByRole('option', { name: '버전 2' }).click();
    await expect(dialog.getByText(/글자는 바뀌지 않았습니다/)).toBeVisible();
});

test('본문이 없는 형식은 비교 버튼이 없다', async ({ page }) => {
    await openWorkspace(page);
    const name = `${unique('photo')}.png`;
    const photo = { name, mimeType: 'image/png', buffer: Buffer.from('x') };
    await upload(page, photo);
    await replaceFile(page, photo);

    await rowMenu(page, name, '버전 기록');
    await row(page, '버전 1').hover();
    await expect(page.getByRole('button', { name: '버전 다운로드' })).toBeVisible();
    await expect(page.getByRole('button', { name: '현재 버전과 비교' })).toHaveCount(0);
});
