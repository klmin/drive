import { register } from 'node:module';
import test from 'node:test';
import assert from 'node:assert/strict';

register('./support/hooks.mjs', import.meta.url);
const { inOrder, isComparable } = await import('@/features/drive/utils/versionCompare');

test('본문이 있는 형식만 비교 버튼을 보인다', () => {
    for (const ext of ['pdf', 'DOCX', 'hwp']) assert.equal(isComparable(ext), true, ext);
    for (const ext of ['png', 'mp4', 'dwg', '', null, undefined])
        assert.equal(isComparable(ext), false, String(ext));
});

test('어느 쪽을 먼저 골라도 앞 버전이 앞에 온다', () => {
    const [v1, v2] = [{ versionNumber: 1 }, { versionNumber: 2 }];
    assert.deepEqual(inOrder(v2, v1), [v1, v2]);
    assert.deepEqual(inOrder(v1, v2), [v1, v2]);
});
