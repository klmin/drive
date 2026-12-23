import { expect, test as setup } from '@playwright/test';
import type { APIRequestContext } from '@playwright/test';
import { accounts, PASSWORD, stateOf, TENANT } from './support/accounts';
import type { AccountName } from './support/accounts';
import { apiLogin, createTenant } from './support/api';
import { login } from './support/app';
import { BASE_URL } from '../../playwright.config';

async function createUser(api: APIRequestContext, name: AccountName, un: string) {
    const res = await api.post('admins/users', {
        multipart: {
            ui: accounts[name].id,
            encPwd: PASSWORD,
            un,
            roles: 'USER',
            tq: String(500 * 1024 ** 2),
        },
    });
    // 스택을 다시 만들지 않고 재실행하면 이미 있다
    expect([201, 400, 409], await res.text()).toContain(res.status());
}

setup('테넌트·사용자 만들기', async () => {
    const superAdmin = await apiLogin('superAdmin');
    const domain = await superAdmin.get('super-admin/base-domain').then(r => r.json());
    if (!domain.data.baseDomainSeq) {
        const res = await superAdmin.put('super-admin/base-domain', { data: { bd: BASE_URL } });
        expect(res.ok(), await res.text()).toBe(true);
    }
    const tenants = await superAdmin.get('super-admin/tenants?ps=100&pn=1').then(r => r.json());
    if (!tenants.data.some((tenant: { tenantName: string }) => tenant.tenantName === TENANT)) {
        await createTenant(superAdmin, TENANT, accounts.acmeAdmin.id);
    }
    const admin = await apiLogin('admin');
    // 전체 공개 링크는 기본이 꺼짐 — 공유 테스트용으로 켠다
    const sharing = await admin.patch('admins/share-settings', {
        data: { se: true, esa: true, sua: true, ola: true, pa: true },
    });
    expect(sharing.ok(), await sharing.text()).toBe(true);
    await createUser(admin, 'alice', 'Alice');
    await createUser(admin, 'bob', 'Bob');
    await createUser(await apiLogin('acmeAdmin'), 'acmeUser', 'Carol');
});

for (const name of Object.keys(accounts) as AccountName[]) {
    setup(`${name} 화면 로그인`, async ({ page }) => {
        await login(page, name);
        await page.context().storageState({ path: stateOf(name) });
    });
}
