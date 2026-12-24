// 사용자 이름 길이 검사(shared/utils/userUtils.ts validateUserNameMaxLength) — 서버·DB 처럼 이모지도 한 글자로 센다
import test from 'node:test';
import assert from 'node:assert/strict';
import { register } from 'node:module';

register('./support/hooks.mjs', import.meta.url);
const { validateUserNameMaxLength: validate } = await import('@/shared/utils/userUtils');

const t = key => key;

for (const char of ['가', '😀']) {
    test(`accepts 50 and rejects 51 characters of ${char}`, () => {
        validate(char.repeat(50), t);
        assert.throws(() => validate(char.repeat(51), t), /maxLengthUserName/);
    });
}
