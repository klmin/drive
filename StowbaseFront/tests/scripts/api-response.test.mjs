// shared/utils/apiResponse — shared/utils/api 의 서로 다른 반환 모양(axios 응답·본문·실패 값)을 본문으로 맞추는 규칙
import test from 'node:test';
import assert from 'node:assert/strict';
import { register } from 'node:module';

register('./support/hooks.mjs', import.meta.url);
const { body, errorCodeOf, isApiError } = await import('@/shared/utils/apiResponse');

const ok = { result: true, code: 200, message: 'OK', data: { url: 'u' } };
const error = { result: false, code: 403, errorCode: 'AUTH_007', message: 'no' };

const response = data => ({ status: 200, headers: {}, config: {}, data });

test('body unwraps an axios response and keeps a body as is', () => {
    assert.equal(body(response(ok)), ok);
    assert.equal(body(ok), ok);
    // 봉투 안 data 에 code 가 있어도 본문은 본문 — axios 응답 여부는 응답 고유 키로 본다
    const withCode = { result: true, code: 200, data: { code: 'SHARE_TYPE' } };
    assert.equal(body(withCode), withCode);
    assert.equal(body(error), error);
    assert.equal(body(null), null);
    assert.equal(body(undefined), undefined);
});

test('isApiError is true only for a failure body', () => {
    assert.equal(isApiError(error), true);
    assert.equal(isApiError(ok), false);
    assert.equal(isApiError(response(ok)), false);
    assert.equal(isApiError(null), false);
    assert.equal(isApiError(undefined), false);
});

test('errorCodeOf reads errorCode from any failure shape', () => {
    assert.equal(errorCodeOf(error), 'AUTH_007');
    // result 없이 온 본문(필터가 직접 쓴 응답 등)도 읽는다
    assert.equal(errorCodeOf({ code: 429, errorCode: 'REQUEST_013' }), 'REQUEST_013');
    assert.equal(errorCodeOf(ok), undefined);
    assert.equal(errorCodeOf('<html>502</html>'), undefined);
    assert.equal(errorCodeOf({ errorCode: 13 }), undefined);
    assert.equal(errorCodeOf(null), undefined);
    assert.equal(errorCodeOf(undefined), undefined);
});
