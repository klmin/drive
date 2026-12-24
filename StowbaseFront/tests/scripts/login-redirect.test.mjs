// shared/utils/authTokens — MFA·SSO 를 거치는 동안 보관하는 로그인 뒤 복귀 경로
import test from 'node:test';
import assert from 'node:assert/strict';
import { register } from 'node:module';

const fakeStorage = () => {
    const store = new Map();
    return {
        getItem: key => store.get(key) ?? null,
        setItem: (key, value) => store.set(key, String(value)),
        removeItem: key => store.delete(key),
        clear: () => store.clear(),
        entries: () => store.entries(),
    };
};
globalThis.sessionStorage = fakeStorage();
globalThis.localStorage = fakeStorage();
globalThis.window = { location: { pathname: '/login/' } };

const source = code => `data:text/javascript,${encodeURIComponent(code)}`;
register('./support/hooks.mjs', import.meta.url, {
    data: {
        mocks: {
            '@/shared/utils/api': source('export const getLanguageCode = () => "ko";'),
            '@/shared/utils/tenantPrefix': source(`
                export const getTenantSlug = () => globalThis.slug ?? null;
                export const tenantCookiePath = () => '/';
                export const stripTenantPrefix = path => path;
                export const detectTenantPrefix = path => path.match(/^\\/t\\/[^/]+/)?.[0] ?? '';
            `),
            '@/shared/utils/apiKeySession': source(
                'export const hasApiKeySession = () => false; export const clearApiKeySession = () => {};'
            ),
            'js-cookie': source('export default { get() {}, set() {}, remove() {} };'),
        },
    },
});
const auth = await import('@/shared/utils/authTokens');

test.beforeEach(() => {
    sessionStorage.clear();
    localStorage.clear();
    globalThis.slug = null;
});

test('the return path is taken once', () => {
    auth.saveLoginRedirect('/s?t=a');
    assert.equal(auth.takeLoginRedirect(), '/s?t=a');
    assert.equal(auth.takeLoginRedirect(), '');
});

test('a login without a return path drops the previous one', () => {
    auth.saveLoginRedirect('/s?t=a');
    auth.saveLoginRedirect('');
    assert.equal(auth.takeLoginRedirect(), '');
});

test('paths are kept per tenant', () => {
    globalThis.slug = 'acme';
    auth.saveLoginRedirect('/s?t=a');
    globalThis.slug = 'other';
    assert.equal(auth.takeLoginRedirect(), '');
    globalThis.slug = 'acme';
    assert.equal(auth.takeLoginRedirect(), '/s?t=a');
});

test('external and expired paths are rejected', t => {
    auth.saveLoginRedirect('//evil.example');
    assert.equal(auth.takeLoginRedirect(), '');

    t.mock.timers.enable({ apis: ['Date'] });
    auth.saveLoginRedirect('/home');
    t.mock.timers.tick(30 * 60 * 1000);
    assert.equal(auth.takeLoginRedirect(), '');
});

/** 지금 탭의 sessionStorage 를 떼어 두고 새 탭을 연다. 돌려준 함수를 부르면 원래 탭으로 돌아온다 */
function openTab() {
    const entries = [...sessionStorage.entries()];
    sessionStorage.clear();
    return () => {
        sessionStorage.clear();
        for (const [key, value] of entries) sessionStorage.setItem(key, value);
    };
}

test('a shared path survives an abandoned MFA and is used once across tabs', () => {
    auth.saveLoginRedirect('/s?t=a', { shared: true });
    const backToFirstTab = openTab();
    auth.keepLoginRedirect();
    openTab(); // MFA 를 그만두고 다시 열었다
    auth.keepLoginRedirect();
    assert.equal(auth.takeLoginRedirect(), '/s?t=a');

    backToFirstTab();
    assert.equal(auth.takeLoginRedirect(), '');
});

test("a tab's own path wins over the shared one", t => {
    t.mock.timers.enable({ apis: ['Date'], now: 1000 });
    auth.saveLoginRedirect('/s?t=a', { shared: true });
    const backToFirstTab = openTab();
    t.mock.timers.tick(1);
    auth.saveLoginRedirect('/s?t=b', { shared: true });
    const backToSecondTab = openTab();

    backToFirstTab();
    assert.equal(auth.takeLoginRedirect(), '/s?t=a');
    backToSecondTab();
    assert.equal(auth.takeLoginRedirect(), '/s?t=b');
});

test("finishing one tab keeps another tab's shared path", t => {
    t.mock.timers.enable({ apis: ['Date'], now: 1000 });
    auth.saveLoginRedirect('/s?t=a', { shared: true });
    const backToFirstTab = openTab();
    t.mock.timers.tick(1);
    auth.saveLoginRedirect('/s?t=b', { shared: true });

    backToFirstTab();
    assert.equal(auth.takeLoginRedirect(), '/s?t=a');
    openTab(); // B 의 포털이 연 새 탭
    assert.equal(auth.takeLoginRedirect(), '/s?t=b');
});

test('a used path stays used after later logins', t => {
    t.mock.timers.enable({ apis: ['Date'], now: 1000 });
    auth.saveLoginRedirect('/s?t=a', { shared: true });
    const backToFirstTab = openTab();
    assert.equal(auth.takeLoginRedirect(), '/s?t=a');
    t.mock.timers.tick(1);
    auth.saveLoginRedirect('/s?t=b', { shared: true });
    assert.equal(auth.takeLoginRedirect(), '/s?t=b');

    backToFirstTab();
    assert.equal(auth.takeLoginRedirect(), '');
});

test('a value saved by the previous version is dropped', () => {
    sessionStorage.setItem('loginRedirect:', JSON.stringify({ redirect: '/s?t=a', expiresAt: 1 }));
    assert.equal(auth.takeLoginRedirect(), '');
});

test('the shared path expires sooner and is cleared on logout', t => {
    t.mock.timers.enable({ apis: ['Date'] });
    auth.saveLoginRedirect('/home', { shared: true });
    const backToFirstTab = openTab();
    t.mock.timers.tick(10 * 60 * 1000);
    assert.equal(auth.takeLoginRedirect(), '');
    backToFirstTab();
    assert.equal(auth.takeLoginRedirect(), '/home');

    auth.saveLoginRedirect('/home', { shared: true });
    auth.clearAuth('USER');
    openTab();
    assert.equal(auth.takeLoginRedirect(), '');
});

test('only clearing the user login drops the path', () => {
    auth.saveLoginRedirect('/home');
    auth.clearAuth('ANONYMOUS');
    auth.saveAuth('USER', null);
    assert.equal(auth.takeLoginRedirect(), '/home');
    localStorage.clear();
    auth.saveLoginRedirect('/home');
    auth.clearAuth('USER');
    assert.equal(auth.takeLoginRedirect(), '');
});

test('the later of an MCP login and a link login wins', () => {
    auth.saveOAuth2LoginPending();
    auth.saveLoginRedirect('');
    assert.equal(auth.getOAuth2LoginPending(), true); // 연동 중 실패 뒤 재시도
    auth.saveLoginRedirect('/s?t=a');
    assert.equal(auth.getOAuth2LoginPending(), false);
    auth.saveOAuth2LoginPending();
    assert.equal(auth.takeLoginRedirect(), '');
});
