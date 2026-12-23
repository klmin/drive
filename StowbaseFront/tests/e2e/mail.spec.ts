import {
    confirmDialog,
    expect,
    fillLogin,
    openShare,
    openWorkspace,
    textFile,
    unique,
    upload,
} from './support/app';
import { PASSWORD } from './support/accounts';
import { test } from './support/mail';
import { tenantWithUser } from './support/signIn';

test('SMTP 설정 — 관리자 화면에서 테스트 메일을 보낸다', async ({ page, mail }) => {
    const { prefix, admin, user } = await tenantWithUser('mail-smtp');
    const domain = user.split('@')[1];
    const receiver = `receiver@${domain}`;
    await mail.use(admin, receiver);

    await page.goto(`${prefix}/admin/login/`);
    await fillLogin(page, `admin@${domain}`, PASSWORD);
    // 처음 로그인한 관리자에게 뜨는 비밀번호 변경 안내
    await page.getByRole('button', { name: '다음에' }).click();
    await page.goto(`${prefix}/admin/settings/smtp/`);
    await page.getByRole('button', { name: '테스트 이메일 발송' }).click();
    await page.getByRole('dialog').getByRole('button').last().click();
    await expect(page.getByText('테스트 이메일 발송이 완료되었습니다.')).toBeVisible();
    expect((await mail.received(receiver)).From.Address).toBe('noreply@e2e.test');
});

test('비밀번호 재설정 — 메일의 링크로 바꾸고, 링크는 한 번만 쓸 수 있다', async ({
    page,
    mail,
}) => {
    const { prefix, admin, user } = await tenantWithUser('mail-reset');
    await mail.use(admin, user);
    const newPassword = 'NewPass!2026';

    await page.goto(`${prefix}/login/`);
    await page.getByRole('button', { name: '비밀번호 찾기' }).click();
    await page.getByRole('dialog').getByRole('textbox').fill(user);
    await page.keyboard.press('Enter');
    await expect(page.getByText('이메일을 확인해 주세요')).toBeVisible();

    const { HTML } = await mail.received(user);
    const link = HTML.match(/href="([^"]*reset-password[^"]*)"/)?.[1].replaceAll('&amp;', '&');
    expect(link).toContain(prefix);
    await page.goto(link!);
    await expect(page).toHaveTitle('비밀번호 재설정 - Stowbase');
    await page.getByPlaceholder('새 비밀번호', { exact: true }).fill(newPassword);
    await page.getByPlaceholder('새 비밀번호 확인').fill(newPassword);
    await page.getByRole('dialog').getByRole('button').last().click();
    await expect(page.getByText('비밀번호가 변경되었습니다.')).toBeVisible();
    // 주소가 화면보다 먼저 바뀐다 — 로그인 화면이 그려질 때까지 기다린다
    await expect(page.getByRole('button', { name: '비밀번호 찾기' })).toBeVisible();
    await fillLogin(page, user, newPassword);
    await expect(page).toHaveURL(new RegExp(`${prefix}/home`));

    await page.goto(link!);
    await expect(page.getByText('비밀번호 재설정 링크가 만료되었습니다.')).toBeVisible();
});

test('공유 — 받는 사람에게 파일 이름이 적힌 메일이 간다', async ({ page, mail }) => {
    const { prefix, admin, user } = await tenantWithUser('mail-share');
    const mate = `mate@${user.split('@')[1]}`;
    await mail.use(admin, mate);
    const created = await admin.post('admins/users', {
        multipart: { ui: mate, encPwd: PASSWORD, un: 'Mate', roles: 'USER', tq: '1048576' },
    });
    expect(created.status(), await created.text()).toBe(201);

    await page.goto(`${prefix}/login/`);
    await fillLogin(page, user, PASSWORD);
    await expect(page).toHaveURL(new RegExp(`${prefix}/home`));
    await openWorkspace(page, prefix);
    const name = `${unique('memo')}.txt`;
    await upload(page, textFile(name, '공유 메일'));
    const dialog = await openShare(page, name);
    await dialog.getByRole('textbox').fill('mate');
    await page.getByText(mate).click();
    await confirmDialog(page);

    const { Subject, Text } = await mail.received(mate);
    expect(`${Subject}\n${Text}`).toContain(name);
});
