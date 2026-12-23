import { execFileSync } from 'node:child_process';
import { writeFileSync } from 'node:fs';
import type { Page, TestInfo } from '@playwright/test';
import { expect, test as base } from './app';
import { apiLogin } from './api';

/** stack.sh office 가 띄우는 씽크프리 오피스. 토큰·시크릿은 그 스크립트의 환경변수와 같은 테스트 값이다 */
const OFFICE_URL = `http://localhost:${process.env.E2E_OFFICE_PORT ?? 18085}/cloud-office`;

/** 웹오피스가 문서를 읽고 쓰는 주소가 컨테이너 설정에 박혀 있어 테넌트는 acme 로 고정이다. 꺼져 있으면 건너뛴다 */
export const test = base.extend<{ office: void }>({
    office: [
        async ({ request }, provide, testInfo) => {
            const up = await request.get(`${OFFICE_URL}/`).catch(() => null);
            testInfo.skip(!up?.ok(), '웹오피스가 꺼져 있다 — bash tests/e2e/stack.sh office');
            const admin = await apiLogin('acmeAdmin');
            const res = await admin.put('admins/system-config/office', {
                data: {
                    officeConnectionType: 'onPremise',
                    officeDomain: OFFICE_URL,
                    officeAuthMode: 'ticket',
                    officeHttpStorageAdapterName: 'stowbase-e2e',
                    officeTicketServiceToken: 'e2e-office-ticket-service-token-0001',
                    officeHttpStorageRequestJwtSecret: 'e2e-http-storage-request-secret-0123456789',
                },
            });
            expect(res.ok(), await res.text()).toBe(true);
            await provide();
        },
        { auto: true },
    ],
});

/** `open` 이 새 탭으로 연 편집기가 다 뜰 때까지 기다린다 */
export async function openEditor(page: Page, open: () => Promise<void>): Promise<Page> {
    const opened = page.context().waitForEvent('page', { timeout: 30_000 });
    await open();
    const editor = await opened;
    await expect(editor, '편집기 — 라이선스 제한 초과 화면이면 README 참고').toHaveTitle(
        / - Thinkfree Office /,
        { timeout: 60_000 }
    );
    await expect(editor.locator('.loading_progress')).toBeHidden({ timeout: 30_000 });
    return editor;
}

/** 드라이브에서 내려받은 docx·xlsx·pptx(zip) 안의 글. 받지 못하면 상태 코드를 돌려줘 다시 시도하게 한다 */
export async function savedText(page: Page, url: string, testInfo: TestInfo): Promise<string> {
    const res = await page.request.get(url, { headers: { 'X-Stowbase-Role': 'USER' } });
    if (!res.ok()) return `HTTP ${res.status()}`;
    const file = testInfo.outputPath('saved.zip');
    writeFileSync(file, await res.body());
    const xml = execFileSync('unzip', ['-p', file, '*.xml'], { encoding: 'utf8' });
    return Array.from(xml.matchAll(/>([^<]+)</g), ([, text]) => text).join('');
}
