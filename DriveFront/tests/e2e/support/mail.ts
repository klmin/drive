import type { APIRequestContext } from '@playwright/test';
import { expect, test as base } from './app';

/** stack.sh mail 이 띄우는 Mailpit */
const MAIL_API = `http://localhost:${process.env.E2E_MAIL_PORT ?? 18025}/api/v1`;
const SMTP_PORT = Number(process.env.E2E_SMTP_PORT ?? 11025);

type Mail = { Subject: string; From: { Address: string }; Text: string; HTML: string };

type MailServer = {
    /** 테넌트의 SMTP 를 Mailpit 으로 맞춘다. `testReceiver` 는 테스트 메일을 받을 주소 */
    use: (admin: APIRequestContext, testReceiver: string) => Promise<void>;
    /** 그 주소로 온 메일이 올 때까지 기다린다 */
    received: (to: string) => Promise<Mail>;
};

/** Mailpit 이 꺼져 있으면 건너뛴다 */
export const test = base.extend<{ mail: MailServer }>({
    mail: async ({ request }, provide, testInfo) => {
        const up = await request.get(`${MAIL_API}/info`).catch(() => null);
        testInfo.skip(!up?.ok(), '메일 서버가 꺼져 있다 — bash tests/e2e/stack.sh mail');
        await provide({
            use: async (admin, testReceiver) => {
                const res = await admin.post('admins/smtp-config', {
                    data: {
                        clientName: 'mailpit',
                        host: 'localhost',
                        port: SMTP_PORT,
                        encryptionType: 'NONE',
                        authType: 'IDPW',
                        username: 'e2e',
                        encPwd: 'e2e',
                        fromAddress: 'noreply@e2e.test',
                        testReceiverAddress: testReceiver,
                    },
                });
                expect(res.ok(), await res.text()).toBe(true);
            },
            received: async to => {
                let id = '';
                await expect
                    .poll(
                        async () => {
                            const params = { query: `to:"${to}"` };
                            const res = await request.get(`${MAIL_API}/search`, { params });
                            id = (await res.json()).messages[0]?.ID ?? '';
                            return id;
                        },
                        { message: `${to} 로 온 메일`, timeout: 20_000 }
                    )
                    .not.toBe('');
                return (await request.get(`${MAIL_API}/message/${id}`)).json();
            },
        });
    },
});
