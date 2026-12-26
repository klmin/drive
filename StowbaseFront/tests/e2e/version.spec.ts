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
import { xlsxFile } from './support/xlsx';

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

test('엑셀 버전 비교 — 바뀐 칸을 시트와 행·열로 보인다', async ({ page }) => {
    await openWorkspace(page);
    const name = `${unique('sales')}.xlsx`;
    const rows = [
        ['이름', '금액'],
        ['김하나', '100'],
        ['이두리', '200'],
    ];
    await upload(page, xlsxFile(name, '매출', rows));
    await replaceFile(
        page,
        xlsxFile(name, '매출', [rows[0], ['정다섯', '50'], rows[1], ['이두리', '250']])
    );

    await rowMenu(page, name, '버전 기록');
    await row(page, '버전 1').hover();
    await page.getByRole('button', { name: '현재 버전과 비교' }).click();

    const sheet = page.getByRole('dialog').getByRole('region', { name: '매출' });
    await expect(sheet.getByRole('row')).toHaveCount(2);
    await expect(sheet.getByRole('row', { name: '2행 추가' }).locator('ins')).toHaveText([
        '정다섯',
        '50',
    ]);
    const edited = sheet.getByRole('row', { name: '3행 → 4행' });
    await expect(edited).toContainText('이두리');
    await expect(edited.locator('del')).toHaveText('200');
    await expect(edited.locator('ins')).toHaveText('250');
});

// 스택에는 AI 제공자가 없다 — 설정과 요약 응답만 바꿔 화면을 본다
test('바뀐 점 요약 — 눌렀을 때만 만들고, 실패하면 다시 누를 수 있다', async ({
    page,
    problems,
}) => {
    await page.route(/\/api\/v1\/config(\?|$)/, async route => {
        const res = await route.fetch();
        const json = await res.json();
        await route.fulfill({
            response: res,
            json: { ...json, data: { ...json.data, documentAiStatus: true } },
        });
    });
    const asked: URL[] = [];
    await page.route(/\/versions\/compare\/summary/, route => {
        asked.push(new URL(route.request().url()));
        if (asked.length === 1)
            return route.fulfill({ status: 502, json: { result: false, code: 502, message: '' } });
        const data = {
            status: 'COMPARED',
            fromVersion: 1,
            toVersion: 2,
            summary: '- 계약 금액: 100만원 → 200만원',
            partial: false,
        };
        return route.fulfill({ json: { result: true, code: 200, message: 'ok', data } });
    });
    await openWorkspace(page);
    const name = `${unique('contract')}.txt`;
    await upload(page, textFile(name, '계약 금액은 100만원으로 한다.'));
    await replaceFile(page, textFile(name, '계약 금액은 200만원으로 한다.'));

    await rowMenu(page, name, '버전 기록');
    await row(page, '버전 1').hover();
    await page.getByRole('button', { name: '현재 버전과 비교' }).click();
    const dialog = page.getByRole('dialog').filter({ hasText: '버전 비교' });
    await expect(dialog.locator('ins')).toHaveText('200만원으로');
    expect(asked).toHaveLength(0);

    await dialog.getByRole('button', { name: 'AI로 바뀐 점 요약' }).click();
    await expect(dialog.getByRole('alert')).toHaveText('바뀐 점을 요약하지 못했습니다.');
    await dialog.getByRole('button', { name: '다시 시도' }).click();
    await expect(dialog.getByText('- 계약 금액: 100만원 → 200만원')).toBeVisible();
    expect(asked.at(-1)?.searchParams.get('from')).toBeTruthy();
    problems.length = 0; // 일부러 낸 502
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
