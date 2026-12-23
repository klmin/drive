import { createHmac } from 'node:crypto';
import type { APIRequestContext, Page } from '@playwright/test';
import { copyLink, expect, fillLogin, openWorkspace, textFile, unique, upload } from './app';
import { apiLogin, apiLoginAs, createTenant } from './api';
import { PASSWORD, PATH_MODE, tenantBase } from './accounts';

/** RFC 6238(SHA-1·6자리·30초) */
function totp(secret: string, now = Date.now()): string {
    const bits = [...secret.replace(/=+$/, '')]
        .map(c => 'ABCDEFGHIJKLMNOPQRSTUVWXYZ234567'.indexOf(c).toString(2).padStart(5, '0'))
        .join('');
    const key = Buffer.from((bits.match(/.{8}/g) ?? []).map(b => parseInt(b, 2)));
    const counter = Buffer.alloc(8);
    counter.writeBigUInt64BE(BigInt(Math.floor(now / 30_000)));
    const mac = createHmac('sha1', key).update(counter).digest();
    const code = mac.readUInt32BE(mac[19] & 0xf) & 0x7fffffff;
    return String(code % 1_000_000).padStart(6, '0');
}

/** 로그인 방식·MFA 는 테넌트 단위로 켜지므로 다른 테스트와 섞이지 않게 테넌트와 사용자를 따로 만든다 */
export async function tenantWithUser(
    name: string
): Promise<{ prefix: string; admin: APIRequestContext; user: string }> {
    const slug = unique(name);
    const adminId = `admin@${slug}.test`;
    await createTenant(await apiLogin('superAdmin'), slug, adminId);
    const admin = await apiLoginAs('ADMIN', adminId, slug);
    const user = `user@${slug}.test`;
    const created = await admin.post('admins/users', {
        multipart: { ui: user, encPwd: PASSWORD, un: 'User', roles: 'USER', tq: '1048576' },
    });
    expect(created.status(), await created.text()).toBe(201);
    return { prefix: tenantBase(slug), admin, user };
}

/** `tenantBase` 로 만든 주소의 테넌트 슬러그 */
const tenantOf = (base: string): string =>
    PATH_MODE ? base.split('/').pop()! : new URL(base).hostname.split('.')[0]!;

/** 새 테넌트의 관리자로 화면에서 로그인해 관리자 화면을 연다 */
export async function adminLogin(
    page: Page,
    prefix: string,
    path: string,
    id = `admin@${tenantOf(prefix)}.test`
): Promise<void> {
    await page.goto(`${prefix}/admin/login/`);
    await fillLogin(page, id, PASSWORD);
    // 처음 로그인한 관리자에게 뜨는 비밀번호 변경 안내
    await page.getByRole('button', { name: '다음에' }).click();
    await page.goto(`${prefix}/admin/${path}/`);
}

export async function enableMfa(admin: APIRequestContext): Promise<void> {
    const res = await admin.put('admins/system-config/mfa-status', { data: { enabled: true } });
    expect(res.ok(), await res.text()).toBe(true);
}

export async function useSso(
    admin: APIRequestContext,
    config: { type: 'oidc' | 'jwt'; [key: string]: string }
): Promise<void> {
    const res = await admin.patch('admins/login-settings', {
        data: {
            loginType: config.type,
            providers: [{ displayName: 'E2E IdP', status: 'ACTIVE', config }],
        },
    });
    expect(res.ok(), await res.text()).toBe(true);
}

export const ssoLogin = (page: Page): Promise<void> =>
    page.getByRole('button', { name: '회사 계정으로 로그인' }).click();

/** 로그인한 화면에서 파일을 올리고 조직 링크를 만든다 */
export async function createOrgLink(
    page: Page,
    prefix: string
): Promise<{ link: string; text: string }> {
    const name = `${unique('org')}.txt`;
    const text = `조직 문서 ${name}`;
    await openWorkspace(page, prefix);
    await upload(page, textFile(name, text));
    return { link: await copyLink(page, name, /조직 내부 공개/), text };
}

export async function submitOtp(page: Page, secret: string, at = Date.now()): Promise<void> {
    await page.getByRole('textbox').fill(totp(secret, at));
    await page.getByRole('button', { name: '로그인', exact: true }).click();
}

/** `signIn` 으로 로그인하면 뜨는 MFA 등록 화면을 마치고 비밀키를 돌려준다 */
export async function setupMfa(
    page: Page,
    prefix: string,
    signIn: () => Promise<void>
): Promise<string> {
    const setup = page.waitForResponse(/\/auth\/mfa\/setup$/);
    await signIn();
    await expect(page).toHaveURL(new RegExp(`${prefix}/mfa/setup`));
    const { otpAuthUri } = (await (await setup).json()).data;
    const secret = new URL(otpAuthUri).searchParams.get('secret') ?? '';
    await submitOtp(page, secret);
    return secret;
}
