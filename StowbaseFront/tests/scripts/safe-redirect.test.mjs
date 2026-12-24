// shared/utils/safeRedirect — 로그인 ?redirect= 와 관리자 설정 오류 URL 로 외부·스크립트 URL 로 이동하지 않는지
import test from 'node:test';
import assert from 'node:assert/strict';
import { register } from 'node:module';

register('./support/hooks.mjs', import.meta.url);
const { safeRedirectPath, safeExternalUrl, withRedirect } = await import(
    '@/shared/utils/safeRedirect'
);

test('safeRedirectPath keeps same-origin app paths', () => {
    for (const path of ['/home', '/s?k=a%2Fb', '/t/acme/drive', '/drive#top']) {
        assert.equal(safeRedirectPath(path), path);
    }
});

test('safeRedirectPath rejects paths that leave the origin', () => {
    for (const value of [
        '//evil.example',
        '/\\evil.example',
        '/\t/evil.example',
        '/\n/evil.example',
        'https://evil.example',
        'javascript:alert(1)',
        'home',
        '',
    ]) {
        assert.equal(safeRedirectPath(value), '', JSON.stringify(value));
    }
});

test('safeRedirectPath rejects paths that become protocol-relative', () => {
    for (const value of ['/.//evil.example', '/a/..//evil.example', '/t/acme//evil.example']) {
        assert.equal(safeRedirectPath(value), '', value);
    }
    assert.equal(safeRedirectPath('/t/acme/drive/'), '/t/acme/drive/');
});

test('safeRedirectPath rejects non-string query values', () => {
    for (const value of [1, ['/home'], undefined, null, {}]) {
        assert.equal(safeRedirectPath(value), '');
    }
});

test('safeExternalUrl keeps absolute http and https URLs', () => {
    for (const url of [
        'https://idp.example/error',
        'http://intranet.example:8080/x?y=1',
        'HTTPS://IDP.example',
    ]) {
        assert.equal(safeExternalUrl(url), url);
    }
});

test('safeExternalUrl trims surrounding whitespace like the browser does', () => {
    assert.equal(safeExternalUrl(' https://idp.example/error \n'), 'https://idp.example/error');
});

test('safeExternalUrl rejects script, data, relative and empty values', () => {
    for (const value of [
        'javascript:alert(1)',
        ' javascript:alert(1)',
        'data:text/html,<script>alert(1)</script>',
        '/login',
        '//evil.example',
        'idp.example/error',
        // 서버 @Pattern 이 거부하는 값 — 폼과 서버 판정이 어긋나지 않게
        'https://idp.example/a b',
        'https:idp.example',
        '',
        null,
        undefined,
        42,
    ]) {
        assert.equal(safeExternalUrl(value), '', JSON.stringify(value));
    }
});

test('withRedirect carries the return path on the login URL', () => {
    assert.equal(withRedirect('/login', ''), '/login');
    assert.equal(withRedirect('/login', '/s?t=a&b=1'), '/login?redirect=%2Fs%3Ft%3Da%26b%3D1');
    assert.equal(withRedirect('/login?error=X', '/home'), '/login?error=X&redirect=%2Fhome');
});
