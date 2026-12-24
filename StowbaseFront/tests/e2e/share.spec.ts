import {
    confirmDialog,
    copyLink,
    createFolder,
    expect,
    fillLogin,
    openShare,
    openWorkspace,
    row,
    test,
    textFile,
    unique,
    upload,
} from './support/app';
import { accounts, PASSWORD, stateOf } from './support/accounts';

test.use({ storageState: stateOf('alice'), permissions: ['clipboard-read', 'clipboard-write'] });

test('사용자를 지정해 공유하면 상대의 공유 문서함에 보인다', async ({ page, openAs }) => {
    const name = `${unique('shared')}.txt`;
    await openWorkspace(page);
    await upload(page, textFile(name, '함께 봐요'));
    const dialog = await openShare(page, name);
    await dialog.getByRole('textbox').fill('bob');
    await page.getByText(accounts.bob.id).click();
    await confirmDialog(page);

    const bob = await openAs('bob');
    await bob.goto('/shared/');
    await expect(row(bob, name)).toBeVisible();
    await row(bob, name).dblclick();
    await expect(bob.getByText('함께 봐요')).toBeVisible();
});

test('조직 링크는 로그인한 구성원만 열고, 비로그인은 로그인 뒤 이어서 연다', async ({
    page,
    openAs,
}) => {
    const name = `${unique('org')}.txt`;
    await openWorkspace(page);
    await upload(page, textFile(name, '조직 문서'));
    const link = await copyLink(page, name, /조직 내부 공개/);

    const bob = await openAs('bob');
    await bob.goto(link);
    await expect(bob.getByText('조직 문서')).toBeVisible();

    // 비로그인이면 로그인으로 보내고, 로그인하면 원래 링크를 연다
    const guest = await openAs(null);
    await guest.goto(link);
    await expect(guest).toHaveURL(/\/login\/?\?redirect=/);
    await expect(guest.getByText('조직 문서')).toBeHidden();
    await fillLogin(guest, accounts.bob.id, PASSWORD);
    await expect(guest.getByText('조직 문서')).toBeVisible();

    // 브라우저를 닫았다 열어 로그인 표시 쿠키만 사라진 상태(서버 쿠키는 남음)도 로그인 뒤 링크로 돌아온다
    await guest.context().clearCookies({ name: 'stowbaseRoleType_user' });
    await guest.goto(link);
    await expect(guest).toHaveURL(/\/login\/?\?redirect=/);
    await fillLogin(guest, accounts.bob.id, PASSWORD);
    await expect(guest.getByText('조직 문서')).toBeVisible();

    // 로그인 표시만 남고 세션이 끝난 뒤에 열어도 같다
    await guest.context().clearCookies({ name: /^(?!stowbaseRoleType_user$)/ });
    await guest.goto(link);
    await expect(guest).toHaveURL(/\/login\/?\?redirect=/);
    await fillLogin(guest, accounts.bob.id, PASSWORD);
    await expect(guest.getByText('조직 문서')).toBeVisible();
});

test('공유를 해제하면 받아 둔 다운로드 링크도 막힌다', async ({ page, openAs }) => {
    const headers = { 'X-Stowbase-Role': 'USER' };
    const name = `${unique('revoke')}.txt`;
    const workspace = await openWorkspace(page);
    await upload(page, textFile(name, '0123456789'));
    const listed = await page.request.get('/api/v1/resources', {
        headers,
        params: {
            st: 'MY',
            ps: 20,
            pfs: new URL(workspace, 'http://e2e').searchParams.get('pfs')!,
        },
    });
    const file = (await listed.json()).data[0];
    const share = await page.request.post('/api/v1/shares', {
        headers,
        data: {
            rs: file.resourceSeq,
            st: 'ORG_LINK',
            cv: true,
            ce: false,
            cd: true,
            cu: false,
            cs: false,
        },
    });
    expect(share.status(), await share.text()).toBe(201);

    const bob = await openAs('bob');
    const issued = await bob.request.get(`/api/v1/files/${file.resourceSeq}/download-token`, {
        headers,
        params: { ss: file.userSeq },
    });
    const link = `/api/v1${(await issued.json()).data.linkUrl}`;
    expect((await bob.request.get(link)).status()).toBe(200);

    const { shareSeq } = (await share.json()).data;
    const revoked = await page.request.delete(`/api/v1/shares/${shareSeq}`, { headers });
    expect(revoked.status(), await revoked.text()).toBe(200);

    const resumed = await bob.request.get(link, { headers: { Range: 'bytes=5-' } });
    expect(resumed.status()).toBe(403);
    // 파일 토큰은 폴더 zip 주소에서도 읽힌다
    const zipped = await bob.request.get(link.replace('/files/', '/folders/'));
    expect(zipped.status()).toBe(403);
});

test('전체 공개 링크는 로그인 없이 파일을 본다', async ({ page, openAs }) => {
    const name = `${unique('public')}.txt`;
    await openWorkspace(page);
    await upload(page, textFile(name, '누구나 보는 문서'));
    const link = await copyLink(page, name, /전체 공개/);

    const guest = await openAs(null);
    await guest.goto(link);
    await expect(guest).toHaveURL(/\/s\/preview/);
    await expect(guest.getByText('누구나 보는 문서')).toBeVisible();
    await expect(guest).toHaveTitle('미리보기 - Stowbase');
});

test('전체 공개 폴더를 로그인 없이 연다', async ({ page, openAs }) => {
    const folder = unique('open');
    const workspace = await openWorkspace(page);
    await createFolder(page, folder);
    await row(page, folder).dblclick();
    await expect(row(page, folder)).toBeHidden();
    await upload(page, textFile('안쪽.txt', '폴더 안'));
    await page.goto(workspace);
    const link = await copyLink(page, folder, /전체 공개/);

    const guest = await openAs(null);
    await guest.goto(link);
    await expect(guest).toHaveURL(/\/s\/folder/);
    await expect(guest.getByText('안쪽.txt')).toBeVisible();
    await expect(guest).toHaveTitle('공유 폴더 - Stowbase');
});

test('없는 링크는 공유 오류 화면', async ({ openAs, problems }) => {
    const guest = await openAs(null);
    await guest.goto('/s/?t=no-such-token');
    await expect(guest.getByText('링크에 접근할 수 없습니다')).toBeVisible();
    await expect(guest.getByTestId('route-announcer')).toHaveText('링크 접근 불가 - Stowbase');
    problems.length = 0; // 없는 링크의 404
});
