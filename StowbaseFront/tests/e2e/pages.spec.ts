import { expect, openMenu, test } from './support/app';
import { stateOf, TENANT, tenantBase } from './support/accounts';
import { BASE_URL } from '../../playwright.config';
import type { AccountName } from './support/accounts';

/** [경로, 본문 맨 앞 제목, 탭 제목(생략하면 영역 공통)] — 다른 화면이 연결되면 제목이 달라 실패한다 */
type Screen = [path: string, heading: string, title?: string];

const USER: Screen[] = [
    ['home', '최근 문서함', '홈 - Stowbase'],
    ['drive', '내 드라이브', '내 드라이브 - Stowbase'],
    ['recent', '최근 문서함', '최근 문서함 - Stowbase'],
    ['starred', '중요 문서함', '중요 문서함 - Stowbase'],
    ['shared', '공유 문서함', '공유 문서함 - Stowbase'],
    ['trash', '휴지통 비우기', '휴지통 - Stowbase'],
    ['search?q=e2e', '검색 결과', '검색 결과 - Stowbase'],
    ['setting?menu=general', '사용자 계정', 'Stowbase'],
    ['setting?menu=notifications', '모두 읽음으로 표시', 'Stowbase'],
];
const ADMIN: Screen[] = [
    ['account', '계정 설정'],
    ['accounts/users', '사용자·관리자'],
    ['accounts/pending-deletion', '삭제 대기 계정'],
    ['settings/system-info', '시스템 정보'],
    ['settings/smtp', 'SMTP 설정'],
    ['settings/license', '라이선스 관리'],
    ['settings/office', 'Office 설정'],
    ['settings/storage', '스토리지 설정'],
    ['settings/intellect', '노트 설정 (Beta)'],
    ['settings/document-ai', '문서 AI 설정'],
    ['security/authentication', '2FA'],
    ['security/api-keys', 'API Key 관리'],
    ['security/access-control', '접근 제한 설정'],
    ['security/audit-logs', '감사 로그'],
    ['security/malware', '악성코드 검사'],
    ['security/pii', '민감정보 탐지'],
    ['service/branding', '브랜딩 설정'],
    ['service/share', '공유 설정'],
];
const SUPER_ADMIN: Screen[] = [
    ['account', '계정 설정'],
    ['accounts/tenants', '테넌트 목록'],
    ['accounts/api-keys', 'API Key 관리'],
    ['settings/system-info', '시스템 정보'],
    ['service/share', '공유 설정'],
    ['service/login-settings', '로그인 설정'],
];

const areas: { account: AccountName; root: string; title: string; screens: Screen[] }[] = [
    { account: 'alice', root: '', title: '', screens: USER },
    { account: 'acmeUser', root: tenantBase(TENANT), title: '', screens: USER },
    { account: 'admin', root: '/admin', title: 'Admin Portal - Stowbase', screens: ADMIN },
    {
        account: 'acmeAdmin',
        root: `${tenantBase(TENANT)}/admin`,
        title: 'Admin Portal - Stowbase',
        screens: ADMIN,
    },
    {
        account: 'superAdmin',
        root: '/superadmin',
        title: 'Super Admin Portal - Stowbase',
        screens: SUPER_ADMIN,
    },
];

for (const { account, root, title: areaTitle, screens } of areas) {
    test.describe(`${account} 화면`, () => {
        test.use({ storageState: stateOf(account) });
        for (const [path, heading, title = areaTitle] of screens) {
            test(`${root}/${path}`, async ({ page }) => {
                const [name, query] = path.split('?');
                const refused: string[] = [];
                page.on('response', res => {
                    if ([400, 401, 403].includes(res.status()))
                        refused.push(`${res.status()}: ${res.url()}`);
                });
                await page.goto(`${root}/${name}/${query ? `?${query}` : ''}`);
                await expect(page.getByRole('navigation').first()).toBeVisible();
                await expect(
                    page.getByRole('main').first().getByText(heading, { exact: true }).first()
                ).toBeVisible();
                await expect(page).toHaveTitle(title);
                await page.waitForLoadState('networkidle');
                const { origin, pathname } = new URL(page.url());
                expect(origin + pathname.replace(/\/$/, '')).toBe(
                    new URL(`${root}/${name}`, BASE_URL).href
                );
                expect(refused).toEqual([]);
            });
        }
    });
}

test.describe('화면 이동 안내', () => {
    test.use({ storageState: stateOf('alice') });
    test('옮긴 화면 제목을 스크린리더에 알린다', async ({ page }) => {
        const announcer = page.getByTestId('route-announcer');
        await page.goto('/home/');
        await expect(page).toHaveTitle('홈 - Stowbase');
        await expect(announcer).toBeEmpty();
        for (const menu of ['공유 문서함', '휴지통', '최근 문서함']) {
            await openMenu(page, menu);
            await expect(announcer).toHaveText(`${menu} - Stowbase`);
        }
        await page.goBack();
        await expect(announcer).toHaveText('휴지통 - Stowbase');
    });
});
