// 테스트 로더(support/hooks.mjs) — '@/' 해석과 .ts 읽기. TS 로 옮긴 모듈을 테스트가 그대로 import 할 수 있어야 한다
import test from 'node:test';
import assert from 'node:assert/strict';
import { register } from 'node:module';

register('./support/hooks.mjs', import.meta.url);

test('.ts 모듈을 @/ 로 import 한다(타입 표기·import type 제거)', async () => {
    const { answer } = await import('@/tests/scripts/support/fixture');
    assert.deepEqual(answer(21), { value: 42 });
});

test('.js 모듈은 그대로 import 한다', async () => {
    const { officeSettingsPayload } = await import('@/shared/utils/officeSettings');
    assert.equal(typeof officeSettingsPayload, 'function');
});

test('없는 모듈은 찾은 후보와 함께 실패한다', async () => {
    await assert.rejects(
        import('@/utils/no-such-module'),
        /모듈을 찾을 수 없음: @\/utils\/no-such-module/
    );
});
