import { register } from 'node:module';
import test from 'node:test';
import assert from 'node:assert/strict';

register('./support/hooks.mjs', import.meta.url);
const { clearReload, reloadOnce } = await import('@/shared/utils/reloadOnce');

function browser(href) {
    const store = new Map();
    let reloads = 0;
    globalThis.window = { location: { href, reload: () => reloads++ } };
    globalThis.sessionStorage = {
        getItem: key => store.get(key) ?? null,
        setItem: (key, value) => store.set(key, value),
        removeItem: key => store.delete(key),
    };
    return { reloads: () => reloads };
}

test('같은 주소는 한 번만 새로 읽고, 화면이 뜬 뒤에는 다시 허용한다', () => {
    const { reloads } = browser('https://stowbase.example.com/drive/');
    assert.equal(reloadOnce(), true);
    assert.equal(reloadOnce(), false);
    clearReload();
    assert.equal(reloadOnce(), true);
    assert.equal(reloads(), 2);
});

test('저장소가 막혀 있으면 새로 읽지 않는다', () => {
    const { reloads } = browser('https://stowbase.example.com/drive/');
    globalThis.sessionStorage.getItem = () => {
        throw new Error('blocked');
    };
    assert.equal(reloadOnce(), false);
    assert.equal(reloads(), 0);
});
