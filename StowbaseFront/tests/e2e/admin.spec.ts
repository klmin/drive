import { confirmDialog, expect, row, test, unique } from './support/app';
import { apiLogin, createTenant } from './support/api';
import { PASSWORD, stateOf, tenantBase } from './support/accounts';

test.describe('관리자', () => {
    test.use({ storageState: stateOf('admin') });

    test('메뉴로 화면을 옮겨 다닌다', async ({ page }) => {
        await page.goto('/admin/accounts/users/');
        await expect(row(page, 'alice@e2e.test')).toBeVisible();
        const navigation = page.getByRole('navigation').first();
        for (const [menu, path] of [
            ['삭제 대기 계정', 'accounts/pending-deletion'],
            ['시스템 정보', 'settings/system-info'],
            ['API Key 관리', 'security/api-keys'],
            ['공유 설정', 'service/share'],
        ]) {
            await navigation.getByText(menu, { exact: true }).first().click();
            await expect(page).toHaveURL(new RegExp(`/admin/${path}/?$`));
        }
        await page.goBack();
        await expect(page).toHaveURL(/\/admin\/security\/api-keys\/?$/);
    });

    test('사용자를 등록한다', async ({ page }) => {
        const id = `${unique('new')}@e2e.test`;
        await page.goto('/admin/accounts/users/');
        await page.getByRole('button', { name: '계정 추가' }).click();
        const dialog = page.getByRole('dialog');
        await dialog.getByRole('textbox').nth(0).fill(id);
        await dialog.getByRole('textbox').nth(1).fill(PASSWORD);
        // 이름은 50자까지
        await dialog.getByRole('textbox').nth(2).fill('가'.repeat(51));
        await expect(dialog.getByText('이름은 최대 50자까지 입력할 수 있습니다.')).toBeVisible();
        await expect(dialog.getByRole('button', { name: '추가', exact: true })).toBeDisabled();
        await dialog.getByRole('textbox').nth(2).fill('가'.repeat(50));
        await confirmDialog(page, '추가');
        await expect(row(page, id)).toBeVisible();
    });
});

test('슈퍼관리자 — 테넌트 목록과 메뉴 이동', async ({ openAs }) => {
    // 목록은 최신순 한 페이지라, 스택을 두고 여러 번 돌리면 처음 만든 테넌트는 밀려난다
    const slug = unique('tenant');
    await createTenant(await apiLogin('superAdmin'), slug, `admin@${slug}.test`);
    const page = await openAs('superAdmin');
    await page.goto('/superadmin/accounts/tenants/');
    await expect(row(page, slug)).toBeVisible();

    // 목록에서 새 탭으로 테넌트 관리자 화면에 들어간다 — 테넌트 주소에서 로그인된 상태로 열린다
    const opened = page.context().waitForEvent('page');
    await row(page, slug).getByAltText('admin link').click();
    const tenantAdmin = await opened;
    await expect(tenantAdmin).toHaveURL(new RegExp(`^${tenantBase(slug)}/admin/`));
    await expect(row(tenantAdmin, `admin@${slug}.test`)).toBeVisible();
    await tenantAdmin.close();

    await page.getByRole('navigation').first().getByText('시스템 정보', { exact: true }).click();
    await expect(page).toHaveURL(/\/superadmin\/settings\/system-info\/?$/);
});
