// 관리자 화면의 라이선스 배너 판정(shared/utils/license.ts toLicenseBanner)
import test from 'node:test';
import assert from 'node:assert/strict';
import { register } from 'node:module';
import dayjs from 'dayjs';

register('./support/hooks.mjs', import.meta.url);
const { toLicenseBanner } = await import('@/shared/utils/license');

const inDays = days => dayjs().add(days, 'day').format('YYYY-MM-DD');
const valid = (license = {}) => ({
    state: true,
    availableSeatNum: 1,
    expiresOn: inDays(365),
    ...license,
});
const status = data => ({ data });

test('유효한 라이선스는 배너가 없다', () => {
    assert.equal(toLicenseBanner(valid(), status({ state: true })), null);
});

test('만료 30일 전부터 당일까지 남은 날짜를 알린다', () => {
    const dDayOf = days =>
        toLicenseBanner(valid({ expiresOn: inDays(days) }), status({ state: true }))?.params?.dDay;
    assert.deepEqual([31, 30, 0].map(dDayOf), [undefined, 30, 0]);
});

test('계정 수 초과는 만료보다 먼저 알린다', () => {
    const license = valid({
        state: false,
        availableSeatNum: -1,
        currentSeatNum: 6,
        constrainValue: 5,
    });
    assert.deepEqual(toLicenseBanner(license, status({ state: false, availableSeatNum: -1 })), {
        status: 'SEAT_EXCEEDED',
        params: { usedSeats: 6, totalSeats: 5 },
    });
});

test('만료된 라이선스는 만료일을 알린다', () => {
    const expiresOn = inDays(-1);
    assert.deepEqual(
        toLicenseBanner(valid({ state: false, expiresOn }), status({ state: false, code: 6995 })),
        { status: 'EXPIRED', params: { expireDate: expiresOn } }
    );
});

test('온라인 인증에 실패하면 유예 중이어도 알린다', () => {
    const failed = toLicenseBanner(valid({ state: false }), status({ state: false, code: 6895 }));
    const grace = toLicenseBanner(valid({ authStatus: 'GRACE_PERIOD' }), status({ state: true }));
    assert.deepEqual([failed, grace], [{ status: 'AUTH_FAILED' }, { status: 'AUTH_FAILED' }]);
});

test('상태 응답이 없거나 미등록이면 이 함수는 배너를 내지 않는다', () => {
    const license = valid({ state: false });
    assert.equal(toLicenseBanner(license, null), null);
    assert.equal(toLicenseBanner(license, { code: 6998 }), null);
});
