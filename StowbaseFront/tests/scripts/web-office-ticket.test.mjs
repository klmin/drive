// 웹오피스 URL 발급(features/drive/apis/webOfficeApi.ts) — 앱 모드·티켓 요청 본문·오피스 꺼짐
import test from 'node:test';
import assert from 'node:assert/strict';
import { register } from 'node:module';

register('./support/hooks.mjs', import.meta.url, {
    data: {
        mocks: { '@/shared/utils/api': new URL('./web-office/fakeApi.mjs', import.meta.url).href },
    },
});
const { getOfficeViewUrl, getOfficeEditUrl } = await import('@/features/drive/apis/webOfficeApi');

function setup(enabled = true) {
    const calls = [];
    globalThis.webOfficeFake = { enabled, calls };
    return { getOfficeViewUrl, getOfficeEditUrl, calls };
}
test('uses the saved Office mode by omitting an explicit authMode', async () => {
    const api = setup();
    const url = await api.getOfficeEditUrl(
        { resourceSeq: 12, sharedByUserSeq: 4, resourceName: 'a.docx', canDownload: true },
        { userSeq: 9, userName: 'untrusted name', userLanguage: 'ko' }
    );
    assert.equal(url, 'https://office.test/cloud-office/api/open-document?ticket=issued');
    assert.equal(api.calls[0][0], 'office/client-sessions');
    // 전송 본문 기준(undefined 필드는 JSON 에서 빠진다)
    assert.deepEqual(JSON.parse(JSON.stringify(api.calls[0][1])), {
        ownerUserSeq: 4,
        resourceSeq: 12,
        app: 'WRITE_EDITOR',
        lang: 'ko_KR',
    });
});
test('read-only URLs use Viewer for every supported format', async () => {
    for (const [ext, app] of [
        ['docx', 'WRITE_VIEWER'],
        ['xlsx', 'CALC_VIEWER'],
        ['pptx', 'SHOW_VIEWER'],
        ['pdf', 'PDF_VIEWER'],
    ]) {
        const api = setup();
        await api.getOfficeViewUrl(
            { resourceSeq: 12, userSeq: 4, resourceName: 'a.' + ext },
            { userSeq: 4 }
        );
        assert.equal(api.calls[0][1].app, app);
    }
});
test('PDF edit entry remains read-only and never requests Watcher', async () => {
    const api = setup();
    await api.getOfficeEditUrl(
        { resourceSeq: 12, userSeq: 4, resourceName: 'a.pdf' },
        { userSeq: 4 }
    );
    assert.equal(api.calls[0][1].app, 'PDF_VIEWER');
});
test('missing document and unsupported files do not issue tickets', async () => {
    const api = setup();
    await api.getOfficeEditUrl(null, {});
    await api.getOfficeEditUrl({ resourceName: 'a.xyz' }, {});
    assert.equal(api.calls.length, 0);
});

test('explicit legacy selection is sent to BE', async () => {
    const api = setup();
    await api.getOfficeEditUrl(
        { resourceSeq: 12, userSeq: 4, resourceName: 'a.docx' },
        { userSeq: 4 },
        false,
        'legacy'
    );
    assert.equal(api.calls[0][0], 'office/client-sessions');
    assert.equal(api.calls[0][1].authMode, 'legacy');
});

test('disabled Office does not request a document URL', async () => {
    const api = setup(false);
    assert.equal(
        await api.getOfficeEditUrl({ resourceSeq: 12, resourceName: 'a.docx' }, { userSeq: 4 }),
        undefined
    );
    assert.equal(api.calls.length, 0);
});

test('a Post retried after token reissue (axios response) still yields the URL', async () => {
    const api = setup();
    globalThis.webOfficeFake.retried = true;
    assert.equal(
        await api.getOfficeEditUrl({ resourceSeq: 12, resourceName: 'a.docx' }, { userSeq: 4 }),
        'https://office.test/cloud-office/api/open-document?ticket=issued'
    );
});
