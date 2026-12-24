import { readFile } from 'node:fs/promises';
import {
    confirmDialog,
    createFolder,
    expect,
    openMenu,
    openWorkspace,
    row,
    rowMenu,
    test,
    textFile,
    unique,
    upload,
} from './support/app';
import { stateOf, TENANT, tenantBase } from './support/accounts';

for (const [mode, account, prefix] of [
    ['기본 테넌트', 'alice', ''],
    ['다른 테넌트', 'acmeUser', tenantBase(TENANT)],
] as const) {
    test.describe(`드라이브 — ${mode}`, () => {
        test.use({ storageState: stateOf(account) });
        let workspace: string;
        test.beforeEach(async ({ page }) => {
            workspace = await openWorkspace(page, prefix);
        });

        test('업로드·미리보기·다운로드', async ({ page }) => {
            const name = `${unique('memo')}.txt`;
            await upload(page, textFile(name, '안녕하세요 e2e'));
            await row(page, name).dblclick();
            await expect(page.getByText('안녕하세요 e2e')).toBeVisible();
            await page.getByRole('button', { name: 'close' }).click();

            const download = page.waitForEvent('download');
            await rowMenu(page, name, '다운로드');
            const file = await download;
            expect(file.suggestedFilename()).toBe(name);
            expect(await readFile(await file.path(), 'utf8')).toBe('안녕하세요 e2e');
        });

        test('다운로드 이어받기 — 같은 링크로 남은 부분만, 내용이 다르면 처음부터', async ({
            page,
        }) => {
            const name = `${unique('resume')}.txt`;
            await upload(page, textFile(name, '0123456789'));
            const download = page.waitForEvent('download');
            await rowMenu(page, name, '다운로드');
            const url = (await download).url();

            const full = await page.request.get(url);
            expect(full.status()).toBe(200);
            expect(full.headers()['accept-ranges']).toBe('bytes');
            const etag = full.headers()['etag']!;

            const rest = await page.request.get(url, {
                headers: { Range: 'bytes=6-', 'If-Range': etag },
            });
            expect(rest.status()).toBe(206);
            expect(rest.headers()['content-range']).toBe('bytes 6-9/10');
            expect(await rest.text()).toBe('6789');

            const changed = await page.request.get(url, {
                headers: { Range: 'bytes=6-', 'If-Range': '"other"' },
            });
            expect(changed.status()).toBe(200);
            expect(await changed.text()).toBe('0123456789');

            const outside = await page.request.get(url, { headers: { Range: 'bytes=10-' } });
            expect(outside.status()).toBe(416);
            expect(outside.headers()['content-range']).toBe('bytes */10');
        });

        test('이름 변경·중요 표시·휴지통·복원', async ({ page }) => {
            const base = unique('note');
            await upload(page, textFile(`${base}.txt`, 'x'));

            await rowMenu(page, `${base}.txt`, /이름 변경/);
            const dialog = page.getByRole('dialog');
            await dialog.getByRole('textbox').fill(`${base}-new`);
            await confirmDialog(page);
            await expect(row(page, `${base}-new.txt`)).toBeVisible();

            await rowMenu(page, `${base}-new.txt`, '중요 문서함에 추가');
            await openMenu(page, '중요 문서함');
            await expect(page).toHaveURL(new RegExp(`${prefix}/starred/?$`));
            await expect(row(page, `${base}-new.txt`)).toBeVisible();

            await rowMenu(page, `${base}-new.txt`, /휴지통으로 이동/);
            await confirmDialog(page);
            await expect(row(page, `${base}-new.txt`)).toBeHidden();

            await openMenu(page, '휴지통');
            await expect(row(page, `${base}-new.txt`)).toBeVisible();
            await rowMenu(page, `${base}-new.txt`, /복원/);
            await confirmDialog(page, /복원|확인/);
            await expect(row(page, `${base}-new.txt`)).toBeHidden();
            await page.goto(workspace);
            await expect(row(page, `${base}-new.txt`)).toBeVisible();
            // 중요 문서함에 쌓이면 다음 실행에서 새 파일이 화면 밖으로 밀린다
            await rowMenu(page, `${base}-new.txt`, /중요 문서함에서/);
        });

        test('폴더 만들기·이동·새로고침·뒤로 가기', async ({ page }) => {
            const folder = unique('folder');
            const file = `${unique('inner')}.txt`;
            await createFolder(page, folder);
            await upload(page, textFile(file, 'x'));

            await rowMenu(page, file, /^이동/);
            const dialog = page.getByRole('dialog');
            await dialog.getByRole('row').filter({ hasText: folder }).click();
            await confirmDialog(page, '이동');
            await expect(row(page, file)).toBeHidden();

            await row(page, folder).dblclick();
            await expect(row(page, file)).toBeVisible();
            await expect(page).not.toHaveURL(new RegExp(`${workspace.split('?')[1]}$`));
            const inside = page.url();
            await page.reload();
            await expect(row(page, file)).toBeVisible();
            await page.goBack();
            await expect(row(page, folder)).toBeVisible();
            await page.goForward();
            await expect(page).toHaveURL(inside);
            await expect(row(page, file)).toBeVisible();
        });

        test('검색', async ({ page }) => {
            const name = unique('findme');
            await upload(page, textFile(`${name}.txt`, 'x'));
            const box = page.getByPlaceholder('드라이브에서 검색');
            await box.fill(name);
            await box.press('Enter');
            await expect(page).toHaveURL(new RegExp(`${prefix}/search`));
            await expect(row(page, name)).toBeVisible();
        });
    });
}

test.describe('큰 파일', () => {
    test.use({ storageState: stateOf('alice') });
    test('청크 업로드', async ({ page }) => {
        test.slow();
        await openWorkspace(page);
        const name = `${unique('big')}.bin`;
        const parts: string[] = [];
        page.on('request', request => {
            if (request.method() === 'PUT' && request.url().includes('/parts/'))
                parts.push(request.url());
        });
        await upload(page, {
            name,
            mimeType: 'application/octet-stream',
            buffer: Buffer.alloc(40 * 1024 ** 2, 7),
        });
        await expect(row(page, name)).toBeVisible();
        expect(parts.length).toBeGreaterThan(1);
    });
});
