// shared/utils/api PostStream — 스트림으로 청해도 오류 처리(재발급·오류 본문)가 다른 메서드와 같은지, 실제 HTTP 로 본다
import test from 'node:test';
import assert from 'node:assert/strict';
import http from 'node:http';
import { register } from 'node:module';

globalThis.window = Object.assign(new EventTarget(), { location: { pathname: '/assistant/' } });

const source = code => `data:text/javascript,${encodeURIComponent(code)}`;
register('./support/hooks.mjs', import.meta.url, {
    data: {
        mocks: {
            '@/shared/utils/authTokens': source(`
                export const clearAuth = () => {};
                export const inferRoleFromPath = () => 'USER';
                export const isLoggedIn = () => true;
                export const normalizeRole = role => role ?? 'USER';
            `),
            '@/shared/utils/apiKeySession': source(
                'export const getApiKeySession = () => null; export const clearApiKeySession = () => {};'
            ),
            '@/shared/utils/localeUtils': source('export const resolveLocale = l => l;'),
            '@/shared/utils/tenantPrefix': source(`
                export const tenantHref = p => p;
                export const stripTenantPrefix = p => p;
                export const isTenantError = () => false;
            `),
            '@/shared/utils/safeRedirect': source('export const withRedirect = p => p;'),
        },
    },
});
const { default: api, setAppConfig } = await import('@/shared/utils/api');

let handle;
const requests = [];
const server = http.createServer((req, res) => {
    requests.push(req.url);
    req.resume();
    handle(req, res);
});
test.before(async () => {
    await new Promise(resolve => server.listen(0, '127.0.0.1', resolve));
    setAppConfig({ apiUrl: `http://127.0.0.1:${server.address().port}` });
});
test.after(() => {
    server.closeAllConnections();
    server.close();
});
test.beforeEach(() => {
    requests.length = 0;
});

const json = (res, status, body) => {
    res.writeHead(status, { 'Content-Type': 'application/json' });
    res.end(JSON.stringify(body));
};

test('본문이 끝나기 전에 스트림을 돌려준다', async () => {
    let finish;
    handle = (req, res) => {
        assert.equal(req.headers.accept, 'text/event-stream');
        res.writeHead(200, { 'Content-Type': 'text/event-stream' });
        res.write('첫 조각');
        finish = () => res.end();
    };
    const res = await api.PostStream('ask', { question: 'q' });
    const reader = res.data.getReader();
    assert.equal(new TextDecoder().decode((await reader.read()).value), '첫 조각');
    finish();
    assert.equal((await reader.read()).done, true);
});

test('토큰이 만료됐으면 재발급하고 다시 보내 스트림을 받는다', async () => {
    let expired = true;
    handle = (req, res) => {
        if (req.url === '/token/reissue') return json(res, 200, { code: 200 });
        if (expired) {
            expired = false;
            return json(res, 401, { result: false, code: 401, errorCode: 'AUTH_002' });
        }
        res.end('답');
    };
    const res = await api.PostStream('ask', {});
    assert.equal(await new Response(res.data).text(), '답');
    assert.deepEqual(requests, ['/ask', '/token/reissue', '/ask']);
});

test('오류는 스트림이 아니라 오류 본문으로 준다 — JSON 이 아니면 undefined', async () => {
    const error = { result: false, code: 409, errorCode: 'DOCUMENT_AI_011', message: '가득 참' };
    handle = (req, res) => json(res, 409, error);
    assert.deepEqual(await api.PostStream('ask', {}), error);

    handle = (req, res) => {
        res.writeHead(502, { 'Content-Type': 'text/html' });
        res.end('<html>502</html>');
    };
    assert.equal(await api.PostStream('ask', {}), undefined);
});
