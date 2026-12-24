import { expect, test as base } from '@playwright/test';
import type { BrowserContext, FrameLocator, Page } from '@playwright/test';
import { accounts, PASSWORD, stateOf } from './accounts';
import type { AccountName } from './accounts';

export { expect };

/** 설정하지 않은 항목은 백엔드가 404 로 답한다 — 화면은 빈 상태를 보인다 */
const UNSET =
    /\/api\/v1\/admins\/((license|branding|smtp-config)(\?|$)|branding\/images\/[\w-]+\?source=custom$)/;

/** 화면에서 난 문제 — 처리되지 않은 예외, 콘솔 오류, 5xx·404 응답 */
function watchProblems(page: Page, problems: string[]): void {
    page.on('pageerror', error => problems.push(`예외: ${error.message}`));
    page.on('console', message => {
        // 응답 실패는 아래에서 상태 코드로 가린다
        if (message.type() !== 'error' || message.text().startsWith('Failed to load resource'))
            return;
        problems.push(`콘솔: ${message.text()}`);
    });
    page.on('response', response => {
        const status = response.status();
        if (status >= 500 || (status === 404 && !UNSET.test(response.url())))
            problems.push(`${status}: ${response.request().method()} ${response.url()}`);
    });
}

type Fixtures = {
    problems: string[];
    openAs: (account: AccountName | null) => Promise<Page>;
};

/**
 * - problems: 모든 테스트가 끝날 때 화면 문제가 없었는지 확인한다. 일부러 오류를 내는 테스트는 `problems.length = 0` 으로 비운다
 * - openAs: 다른 사용자(null 은 비로그인)의 새 브라우저 상태로 페이지를 연다. 이 페이지의 문제도 함께 모은다
 */
export const test = base.extend<Fixtures>({
    problems: [
        async ({ page }, provide) => {
            const problems: string[] = [];
            watchProblems(page, problems);
            await provide(problems);
            expect(problems).toEqual([]);
        },
        { auto: true },
    ],
    openAs: async ({ browser, problems }, provide) => {
        const contexts: BrowserContext[] = [];
        await provide(async account => {
            const context = await browser.newContext({
                storageState: account ? stateOf(account) : { cookies: [], origins: [] },
            });
            contexts.push(context);
            const page = await context.newPage();
            watchProblems(page, problems);
            return page;
        });
        await Promise.all(contexts.map(context => context.close()));
    },
});

export async function login(page: Page, name: AccountName): Promise<void> {
    const account = accounts[name];
    await page.goto(account.login);
    await fillLogin(page, account.id, PASSWORD);
    await expect(page).not.toHaveURL(/login/);
}

export async function fillLogin(page: Page, id: string, password: string): Promise<void> {
    const inputs = page.locator('input');
    await inputs.nth(0).fill(id);
    await inputs.nth(1).fill(password);
    await page.getByRole('button', { name: '로그인', exact: true }).click();
}

/** 왼쪽 위 New 버튼 — 부분 일치로 찾으면 이름에 new 가 든 폴더(시간으로 만든 임의 이름)가 함께 잡힌다 */
export const newButton = (page: Page | FrameLocator) =>
    page.getByRole('button', { name: /\bNew$/ });

/** 목록 행 */
export const row = (page: Page, name: string) => page.getByRole('row').filter({ hasText: name });

/** 행 오른쪽 클릭 메뉴에서 고른다 */
export async function rowMenu(page: Page, name: string, item: string | RegExp): Promise<void> {
    await row(page, name).click({ button: 'right' });
    await page.getByRole('menuitem', { name: item }).click();
}

/**
 * 왼쪽 메뉴로 이동하고 새 화면이 그려질 때까지 기다린다 —
 * 주소가 화면보다 먼저 바뀌어, 주소만 보면 이전 화면에 남은 같은 이름의 행을 누르게 된다
 */
export async function openMenu(page: Page, menu: string): Promise<void> {
    await page.getByRole('navigation').getByText(menu, { exact: true }).click();
    await expect(page).toHaveTitle(`${menu} - Stowbase`);
}

/** 확인 창을 누르고 닫힐 때까지 기다린다 — 열려 있는 동안 뒤 화면은 접근성 트리에서 빠져 '없음'으로 보인다 */
export async function confirmDialog(page: Page, button: string | RegExp = '확인'): Promise<void> {
    const dialog = page.getByRole('dialog');
    await dialog.getByRole('button', { name: button, exact: true }).click();
    await expect(dialog).toBeHidden();
}

export type UploadFile = { name: string; mimeType: string; buffer: Buffer };

export async function upload(page: Page, ...files: UploadFile[]): Promise<void> {
    await newButton(page).click();
    const chooser = page.waitForEvent('filechooser');
    await page.getByRole('menuitem', { name: '파일 업로드' }).click();
    // 큰 파일은 브라우저로 넘기는 데만 10초 가까이 걸린다
    await (await chooser).setFiles(files, { timeout: 30_000 });
    await expect(page.getByText(`${files.length}개 중 ${files.length}개 업로드 완료`)).toBeVisible({
        timeout: 30_000,
    });
    await page.getByRole('img', { name: '닫기' }).click();
}

export const textFile = (name: string, text: string): UploadFile => ({
    name,
    mimeType: 'text/plain',
    buffer: Buffer.from(text),
});

export async function createFolder(page: Page, name: string): Promise<void> {
    await newButton(page).click();
    await page.getByRole('menuitem', { name: '새 폴더' }).click();
    const dialog = page.getByRole('dialog');
    await dialog.getByRole('textbox').fill(name);
    await confirmDialog(page);
    await expect(row(page, name)).toBeVisible();
}

/**
 * 테스트 전용 폴더를 만들어 들어간다. 목록은 화면에 보이는 행만 그리므로(가상 스크롤) 파일이 쌓인 루트에서는
 * 방금 올린 행이 없을 수 있다. 폴더 주소(`/drive/?pfs=번호`)를 돌려준다
 */
export async function openWorkspace(page: Page, prefix = ''): Promise<string> {
    const res = await page.request.post(`${prefix}/api/v1/folders`, {
        headers: { 'X-Stowbase-Role': 'USER' },
        data: { fn: unique('work') },
    });
    expect(res.status(), await res.text()).toBe(201);
    const url = `${prefix}/drive/?pfs=${(await res.json()).data.resourceSeq}`;
    await page.goto(url);
    await expect(newButton(page)).toBeVisible();
    return url;
}

export async function openShare(page: Page, name: string) {
    await rowMenu(page, name, /^공유/);
    return page.getByRole('dialog');
}

/** 일반 접근 권한을 바꾸고 링크를 복사한다 */
export async function copyLink(page: Page, name: string, access: RegExp): Promise<string> {
    const dialog = await openShare(page, name);
    await dialog.getByRole('button', { name: '제한됨' }).click();
    await page.getByRole('menuitem', { name: access }).click();
    await confirmDialog(page);
    await openShare(page, name);
    // 설정을 받아 오면 창이 커진다 — 그 순간에 누르면 버튼을 빗나간다
    await expect(dialog.getByPlaceholder('이메일 주소 또는 이름 입력')).toBeVisible();
    // 클립보드는 브라우저 전체가 함께 쓴다 — 앞 테스트의 링크를 읽지 않게 비운다
    await page.evaluate(() => navigator.clipboard.writeText(''));
    await dialog.getByRole('button', { name: '링크 복사' }).click();
    await expect.poll(() => page.evaluate(() => navigator.clipboard.readText())).toContain('/s');
    return page.evaluate(() => navigator.clipboard.readText());
}

/** 실행마다 다른 이름 — 스택을 다시 만들지 않고 여러 번 돌려도 겹치지 않는다 */
export const unique = (name: string): string => `${name}-${Date.now().toString(36)}`;
