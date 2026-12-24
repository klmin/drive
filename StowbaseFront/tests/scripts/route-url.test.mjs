import { register } from 'node:module';
import test from 'node:test';
import assert from 'node:assert/strict';

register('./support/hooks.mjs', import.meta.url);
const { parseQuery, resolveUrl } = await import('@/shared/utils/routeUrl');

const current = new URL('https://stowbase.example.com/drive/?pfs=1');
const to = url => resolveUrl(url, current).href.replace(current.origin, '');

test('쿼리: 같은 이름은 배열로 모은다', () => {
    assert.deepEqual(parseQuery('?a=1&b=&a=2&a=3'), { a: ['1', '2', '3'], b: '' });
});

test('화면 경로는 끝 슬래시를 맞춘다', () => {
    assert.equal(to('/drive'), '/drive/');
    assert.equal(to('/login?redirect=%2Fdrive%2F#x'), '/login/?redirect=%2Fdrive%2F#x');
    assert.equal(to('/'), '/');
    assert.equal(to('/file.pdf'), '/file.pdf');
});

test('객체 주소: 배열은 되풀이하고 값이 없으면 이름만 남긴다', () => {
    const query = { pfs: 3, ss: undefined, on: true, t: ['a', 'b'] };
    assert.equal(to({ pathname: '/s/folder', query }), '/s/folder/?pfs=3&ss=&on=true&t=a&t=b');
    assert.equal(to({ query: { q: '한글 &' } }), `/drive/?${new URLSearchParams({ q: '한글 &' })}`);
});

test('다른 사이트 주소는 그대로 두고 http(s) 가 아니면 막는다', () => {
    assert.equal(
        resolveUrl('https://office.example.com/view', current).href,
        'https://office.example.com/view'
    );
    assert.equal(resolveUrl('//evil.example.com/a', current).origin, 'https://evil.example.com');
    assert.throws(() => resolveUrl('javascript:alert(1)', current), TypeError);
});
