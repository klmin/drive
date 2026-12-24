// 오피스 설정 폼(shared/utils/officeSettings.ts) — 저장 본문과 입력 오류
import test from 'node:test';
import assert from 'node:assert/strict';
import { register } from 'node:module';

register('./support/hooks.mjs', import.meta.url);
const { officeSettingsPayload, officeSettingsErrors } = await import(
    '@/shared/utils/officeSettings'
);

const payload = value => officeSettingsPayload(value);
test('disabled mode sends no address or secrets', () =>
    assert.deepEqual(
        payload({
            officeConnectionType: 'none',
            officeDomain: 'old',
            officeTicketServiceToken: 'old',
        }),
        { officeConnectionType: 'none' }
    ));
test('legacy excludes ticket token and retains adapter name', () =>
    assert.deepEqual(
        payload({
            officeConnectionType: 'onPremise',
            officeDomain: ' https://office.test ',
            officeAuthMode: 'legacy',
            officeTicketServiceToken: 'ignored',
            officeHttpStorageRequestJwtSecret: 'key',
            officeHttpStorageAdapterName: 'override',
        }),
        {
            officeConnectionType: 'onPremise',
            officeDomain: 'https://office.test',
            officeAuthMode: 'legacy',
            officeHttpStorageRequestJwtSecret: 'key',
            officeHttpStorageAdapterName: 'override',
        }
    ));
const errors = value => officeSettingsErrors(value);
const valid = {
    officeConnectionType: 'onPremise',
    officeDomain: 'https://office.test',
    officeAuthMode: 'ticket',
    officeTicketServiceToken: 'token',
    officeHttpStorageAdapterName: 'drive_1',
    officeHttpStorageRequestJwtSecret: 'k'.repeat(32),
};
test('disabled mode has no input errors', () =>
    assert.deepEqual(errors({ officeConnectionType: 'none' }), {}));
test('complete on-premise settings have no input errors', () =>
    assert.deepEqual(errors(valid), {}));
test('empty required fields are reported as required', () =>
    assert.deepEqual(
        errors({
            ...valid,
            officeDomain: ' ',
            officeTicketServiceToken: '',
            officeHttpStorageAdapterName: '',
            officeHttpStorageRequestJwtSecret: '',
        }),
        {
            officeDomain: 'required',
            officeTicketServiceToken: 'required',
            officeHttpStorageAdapterName: 'required',
            officeHttpStorageRequestJwtSecret: 'required',
        }
    ));
test('legacy mode does not require ticket token', () =>
    assert.deepEqual(
        errors({ ...valid, officeAuthMode: 'legacy', officeTicketServiceToken: '' }),
        {}
    ));
test('malformed address, adapter name and short signing key are invalid', () =>
    assert.deepEqual(
        errors({
            ...valid,
            officeDomain: 'office.test',
            officeHttpStorageAdapterName: '-bad',
            officeHttpStorageRequestJwtSecret: 'short',
        }),
        {
            officeDomain: 'invalid',
            officeHttpStorageAdapterName: 'invalid',
            officeHttpStorageRequestJwtSecret: 'invalid',
        }
    ));
