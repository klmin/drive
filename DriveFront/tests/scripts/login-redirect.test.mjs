// utils/authTokens — MFA·SSO 를 거치는 동안 보관하는 로그인 뒤 복귀 경로
import test from 'node:test';
import assert from 'node:assert/strict';
import { register } from 'node:module';

const store = new Map();
globalThis.sessionStorage = {
    getItem: key => store.get(key) ?? null,
    setItem: (key, value) => store.set(key, String(value)),
    removeItem: key => store.delete(key),
};
globalThis.localStorage = globalThis.sessionStorage;
globalThis.window = { location: { pathname: '/login/' } };

const source = code => `data:text/javascript,${encodeURIComponent(code)}`;
register('./support/hooks.mjs', import.meta.url, {
    data: {
        mocks: {
            '@/utils/api': source('export const getLanguageCode = () => "ko";'),
            '@/utils/tenantPrefix': source(`
                export const getTenantSlug = () => globalThis.slug ?? null;
                export const tenantCookiePath = () => '/';
                export const stripTenantPrefix = path => path;
                export const detectTenantPrefix = path => path.match(/^\\/t\\/[^/]+/)?.[0] ?? '';
            `),
            '@/utils/apiKeySession': source(
                'export const hasApiKeySession = () => false; export const clearApiKeySession = () => {};'
            ),
            'js-cookie': source('export default { get() {}, set() {}, remove() {} };'),
        },
    },
});
const auth = await import('@/utils/authTokens');

test.beforeEach(() => {
    store.clear();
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

test('only clearing the user login drops the path', () => {
    auth.saveLoginRedirect('/home');
    auth.clearAuth('ANONYMOUS');
    auth.saveAuth('USER', null);
    assert.equal(auth.takeLoginRedirect(), '/home');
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
