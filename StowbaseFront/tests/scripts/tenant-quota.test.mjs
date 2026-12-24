// 테넌트 용량 입력 검사(shared/utils/quota.ts validateTenantQuotaCapacity) — 할당량·최소값·스토리지 여유
import test from 'node:test';
import assert from 'node:assert/strict';
import { register } from 'node:module';

register('./support/hooks.mjs', import.meta.url, {
    data: {
        mocks: {
            '@/shared/utils/math': new URL('./tenant-quota/fakeMath.mjs', import.meta.url).href,
        },
    },
});
const { validateTenantQuotaCapacity: validate } = await import('@/shared/utils/quota');

const managed = {
    tenantTotalQuotaByte: 100,
    tenantAllocatedQuotaByte: 100,
    tenantMinimumQuotaByte: 30,
    storageAvailByte: null,
};
const t = key => key;

test('allows down to the allocated minimum', () => {
    validate(30, managed, t);
    assert.throws(() => validate(29, managed, t), /validateBelowAllocated/);
    assert.throws(
        () => validate(50, { ...managed, tenantMinimumQuotaByte: 100 }, t),
        /validateBelowAllocated/
    );
});

test('limits an increase to the storage left', () => {
    assert.throws(
        () => validate(201, { ...managed, storageAvailByte: 100 }, t),
        /validateInsufficient/
    );
    validate(200, { ...managed, storageAvailByte: 100 }, t);
});
