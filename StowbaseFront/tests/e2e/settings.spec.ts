import type { Page } from '@playwright/test';
import {
    confirmDialog,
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
import { adminLogin, tenantWithUser } from './support/signIn';
import { PASSWORD, tenantBase } from './support/accounts';

/** 저장하고 새로고침해도 남는지 본다. 설정은 테넌트 단위라 테스트마다 테넌트를 따로 만든다 */
async function save(page: Page, path: string, confirm = true): Promise<void> {
    const responded = page.waitForResponse(
        r => r.url().endsWith(`/admins/${path}`) && r.request().method() !== 'GET' && r.ok()
    );
    await page.getByRole('main').getByRole('button', { name: '저장', exact: true }).click();
    if (confirm) await confirmDialog(page, /저장|확인/);
    await responded;
    await page.reload();
}

test('공유 설정 — 끄면 사용자는 공유할 수 없다', async ({ page, openAs }) => {
    const { prefix, user } = await tenantWithUser('set-share');
    await adminLogin(page, prefix, 'service/share');
    const sharing = page.getByRole('main').getByRole('checkbox').first();
    await expect(sharing).toBeChecked();
    await sharing.click();
    await save(page, 'share-settings');
    await expect(sharing).not.toBeChecked();

    const visitor = await openAs(null);
    await visitor.goto(`${prefix}/login/`);
    await fillLogin(visitor, user, PASSWORD);
    await expect(visitor).toHaveURL(new RegExp(`${prefix}/home`));
    await openWorkspace(visitor, prefix);
    await upload(visitor, textFile('안내.txt', 'hello'));
    await row(visitor, '안내.txt').click({ button: 'right' });
    await expect(visitor.getByRole('menuitem', { name: /^다운로드/ })).toBeVisible();
    await expect(visitor.getByRole('menuitem', { name: /^공유/ })).toHaveCount(0);
});

test('접근 제한 — 허용 국가와 IP 를 저장한다', async ({ page }) => {
    const { prefix } = await tenantWithUser('set-access');
    await adminLogin(page, prefix, 'security/access-control');
    const main = page.getByRole('main');
    await main.getByRole('checkbox').click();
    await main.getByPlaceholder(/2자리 국가 코드/).fill('KR');
    await page.keyboard.press('Enter');
    await main.getByPlaceholder(/IP 주소 또는 서브넷/).fill('0.0.0.0/0');
    await page.keyboard.press('Enter');
    await save(page, 'system-config/access-restriction-status');
    await expect(main.getByRole('checkbox')).toBeChecked();
    await expect(main.getByText('KR', { exact: true })).toBeVisible();
    await expect(main.getByText('0.0.0.0/0')).toBeVisible();
});

test('브랜딩 — 라이선스 없이도 이름을 바꿔 저장한다', async ({ page }) => {
    const { prefix } = await tenantWithUser('set-brand');
    await adminLogin(page, prefix, 'service/branding');
    const names = page.getByRole('main').getByRole('textbox');
    await names.nth(0).fill('우리회사 드라이브');
    await names.nth(1).fill('우리드라이브');
    // 저장에 성공하면 화면이 스스로 새로고침하고 설정을 다시 읽는다
    const reloaded = page.waitForResponse(
        r => r.url().endsWith('/admins/branding') && r.request().method() === 'GET' && r.ok()
    );
    await page.getByRole('main').getByRole('button', { name: '저장', exact: true }).click();
    await confirmDialog(page, '저장');
    await reloaded;
    await expect(names.nth(0)).toHaveValue('우리회사 드라이브');
    await expect(names.nth(1)).toHaveValue('우리드라이브');
    await expect(page).toHaveTitle(/우리회사 드라이브/);
});

test('스토리지 — 업로드 용량 제한', async ({ page }) => {
    const { prefix } = await tenantWithUser('set-storage');
    await adminLogin(page, prefix, 'settings/storage');
    const main = page.getByRole('main');
    await main.getByRole('button', { name: '수정' }).click();
    await main.getByRole('spinbutton').fill('3');
    await save(page, 'system-config/file-size-limit', false);
    await expect(main.getByText('3 GB')).toBeVisible();
});

test('노트 설정 — 끄면 홈에서 새 노트가 사라진다', async ({ page, openAs }) => {
    const { prefix, user } = await tenantWithUser('set-note');
    const visitor = await openAs(null);
    await visitor.goto(`${prefix}/login/`);
    await fillLogin(visitor, user, PASSWORD);
    await expect(visitor.getByRole('button', { name: /새 노트/ })).toBeVisible();

    await adminLogin(page, prefix, 'settings/intellect');
    const off = page.getByRole('main').getByRole('radio', { name: '사용 안 함' });
    await off.click();
    await save(page, 'system-config/intellect');
    await expect(off).toBeChecked();
    await visitor.reload();
    await expect(
        visitor.getByRole('main').getByRole('button', { name: /내 드라이브/ })
    ).toBeVisible();
    await expect(visitor.getByRole('button', { name: /새 노트/ })).toHaveCount(0);
});

test('Office 연결 설정', async ({ page }) => {
    const { prefix } = await tenantWithUser('set-office');
    await adminLogin(page, prefix, 'settings/office');
    const main = page.getByRole('main');
    await main.getByRole('radio', { name: /On-premise/ }).click();
    await main.getByLabel('TFO 주소').fill('https://office.example.com');
    await main.getByRole('textbox', { name: '티켓 발급용 서비스 토큰' }).fill('s'.repeat(40));
    await main.getByLabel('HTTP Storage 어댑터 이름').fill('e2e-adapter');
    await main.getByRole('textbox', { name: 'HTTP Storage 요청 서명키' }).fill('k'.repeat(40));
    await save(page, 'system-config/office', false);
    await expect(main.getByRole('radio', { name: /On-premise/ })).toBeChecked();
    await expect(main.getByLabel('TFO 주소')).toHaveValue('https://office.example.com');
    await expect(main.getByLabel('HTTP Storage 어댑터 이름')).toHaveValue('e2e-adapter');
});

test('사용자 — 비활성화하면 로그인할 수 없고, 삭제하면 삭제 대기에서 복원한다', async ({
    page,
    openAs,
}) => {
    const { prefix, user } = await tenantWithUser('set-user');
    await adminLogin(page, prefix, 'accounts/users');
    await rowMenu(page, user, '비활성화');
    await confirmDialog(page);
    await expect(row(page, user)).toContainText('비활성화');
    const visitor = await openAs(null);
    await visitor.goto(`${prefix}/login/`);
    await fillLogin(visitor, user, PASSWORD);
    await expect(visitor.getByText('아이디 또는 비밀번호를 확인해 주세요.')).toBeVisible();

    await rowMenu(page, user, '활성화');
    await confirmDialog(page);
    await expect(row(page, user)).not.toContainText('비활성화');
    await rowMenu(page, user, /^삭제/);
    await confirmDialog(page);
    await expect(row(page, user)).toHaveCount(0);
    await page.goto(`${prefix}/admin/accounts/pending-deletion/`);
    await rowMenu(page, user, '복원');
    await confirmDialog(page, /확인|복원/);
    await expect(row(page, user)).toHaveCount(0);
    // 복원한 계정은 비활성화 상태로 돌아온다 — 다시 켜야 로그인할 수 있다
    await page.goto(`${prefix}/admin/accounts/users/`);
    await expect(row(page, user)).toContainText('비활성화');
    await rowMenu(page, user, '활성화');
    await confirmDialog(page);
    await expect(row(page, user)).not.toContainText('비활성화');
    await visitor.goto(`${prefix}/login/`);
    await fillLogin(visitor, user, PASSWORD);
    await expect(visitor).toHaveURL(new RegExp(`${prefix}/home`));
});

test('개인 설정 — 첫 화면과 언어', async ({ page }) => {
    const { prefix, user } = await tenantWithUser('set-me');
    await page.goto(`${prefix}/login/`);
    await fillLogin(page, user, PASSWORD);
    await expect(page).toHaveURL(new RegExp(`${prefix}/home`));
    await page.goto(`${prefix}/setting/?menu=general`);
    const main = page.getByRole('main');
    await main.getByRole('button', { name: '홈 화면 (기본값)' }).click();
    await page.getByRole('menuitem', { name: '내 드라이브' }).click();
    await main.getByRole('button', { name: '자동' }).click();
    await page.getByRole('menuitem', { name: 'English' }).click();
    await main.getByRole('button', { name: '저장', exact: true }).click();
    await confirmDialog(page, /저장|확인/);
    await expect(main.getByRole('button', { name: 'Save', exact: true })).toBeVisible();
    await page.reload();
    await expect(main.getByRole('button', { name: 'Save', exact: true })).toBeVisible();
    // 열린 화면이 401 을 받아 스스로 로그인으로 가면 아래 이동과 겹친다
    await page.goto('about:blank');
    await page.context().clearCookies();
    await page.goto(`${prefix}/login/`);
    const inputs = page.locator('input');
    await inputs.nth(0).fill(user);
    await inputs.nth(1).fill(PASSWORD);
    const visited: string[] = [];
    page.on('framenavigated', frame => visited.push(frame.url()));
    await inputs.nth(1).press('Enter');
    await expect(page).toHaveURL(new RegExp(`${prefix}/drive`));
    // 홈을 거쳐 가지도 않는다
    expect(visited.filter(url => url.includes('/home'))).toEqual([]);
});

test('슈퍼관리자 — 테넌트를 만들고 고친다', async ({ openAs }) => {
    const page = await openAs('superAdmin');
    const slug = unique('made');
    await page.goto('/superadmin/accounts/tenants/');
    await page.getByRole('button', { name: '테넌트 추가' }).click();
    const dialog = page.getByRole('dialog');
    await dialog.getByPlaceholder('테넌트명을 입력하세요').fill(slug);
    await dialog.getByPlaceholder('주소를 입력하세요').fill(slug);
    // 입력란 앞뒤에 붙는 고정 부분 — 실제로 열리는 주소와 같아야 한다
    for (const fixed of tenantBase('{slug}').split('{slug}').filter(Boolean))
        await expect(dialog.getByText(fixed, { exact: true })).toBeVisible();
    await dialog.getByPlaceholder('이름을 입력하세요', { exact: true }).fill('담당자');
    await dialog.getByPlaceholder('이메일을 입력하세요').fill(`admin@${slug}.test`);
    await dialog.getByPlaceholder('초기 비밀번호를 입력하세요').fill(PASSWORD);
    await confirmDialog(page, '추가');
    await expect(row(page, slug)).toBeVisible();
    await rowMenu(page, slug, /수정/);
    const name = dialog.getByPlaceholder('테넌트명을 입력하세요');
    // 창이 열린 뒤 읽어 온 값이 입력을 덮어쓰지 않게 채워지기를 기다린다
    await expect(name).toHaveValue(slug);
    await name.fill(`${slug}-고침`);
    await confirmDialog(page, '저장');
    await expect(row(page, `${slug}-고침`)).toBeVisible();

    const admin = await openAs(null);
    await adminLogin(admin, tenantBase(slug), 'accounts/users');
    await expect(row(admin, `admin@${slug}.test`)).toBeVisible();
});
