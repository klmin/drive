import { copyLink, expect, fillLogin, row, test, textFile, upload } from './support/app';
import { apiLogin } from './support/api';
import { adminLogin, tenantWithUser } from './support/signIn';
import { PASSWORD, SUBDOMAIN } from './support/accounts';
import { BASE_URL } from '../../playwright.config';

// 스택을 E2E_TENANT_MODE=SUBDOMAIN 으로 따로 띄우고 이 파일만 돌린다(README). 브라우저는 *.localhost 를 스스로 127.0.0.1 로 푼다
test.skip(!SUBDOMAIN, 'SUBDOMAIN 모드 스택이 아니다');

test.beforeAll(async () => {
    const superAdmin = await apiLogin('superAdmin');
    const res = await superAdmin.put('super-admin/base-domain', { data: { bd: BASE_URL } });
    expect(res.ok(), await res.text()).toBe(true);
});

test('테넌트 호스트에서 로그인·업로드하고 조직 링크로 돌아온다', async ({ page, openAs }) => {
    const { prefix: origin, user } = await tenantWithUser('sub');
    const { prefix: otherOrigin } = await tenantWithUser('other');

    await adminLogin(page, origin, 'accounts/users', user.replace('user@', 'admin@'));
    await expect(row(page, user)).toBeVisible();

    const visitor = await openAs(null);
    await visitor.context().grantPermissions(['clipboard-read', 'clipboard-write']);
    await visitor.goto(`${origin}/login/`);
    await fillLogin(visitor, user, PASSWORD);
    await expect(visitor).toHaveURL(new RegExp(`^${origin}/home`));
    await visitor.goto(`${origin}/drive/`);
    await upload(visitor, textFile('안내.txt', '서브도메인 문서'));
    const link = await copyLink(visitor, '안내.txt', /조직 내부 공개/);
    expect(link).toMatch(new RegExp(`^${origin}/`));

    // 로그인하지 않은 브라우저: 같은 호스트의 로그인 화면을 거쳐 원래 링크로 돌아온다
    const guest = await openAs(null);
    await guest.goto(link);
    await expect(guest).toHaveURL(new RegExp(`^${origin}/login`));
    await fillLogin(guest, user, PASSWORD);
    await expect(guest.getByText('서브도메인 문서')).toBeVisible();

    // 다른 테넌트 호스트에서는 로그인할 수 없다
    const stranger = await openAs(null);
    await stranger.goto(`${otherOrigin}/login/`);
    await fillLogin(stranger, user, PASSWORD);
    await expect(stranger.getByText('아이디 또는 비밀번호를 확인해 주세요.')).toBeVisible();
});
