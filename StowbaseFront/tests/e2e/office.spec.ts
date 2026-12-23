import type { Page } from '@playwright/test';
import { expect, openWorkspace, row, unique } from './support/app';
import { stateOf, tenantBase } from './support/accounts';
import { openEditor, savedText, test } from './support/office';

test.use({ storageState: stateOf('acmeUser') });

const startTyping = (editor: Page) => editor.mouse.dblclick(640, 400);
const documents = [
    { menu: '새 문서', edit: startTyping },
    { menu: '새 스프레드시트', edit: startTyping },
    {
        menu: '새 프레젠테이션',
        // 슬라이드가 그려지기 전에 누르면 새 슬라이드가 추가된다 — 빈 제목 칸이 보인 뒤에 누른다
        edit: (editor: Page) => editor.locator('#slideObjContainer .ph_empty').first().dblclick(),
    },
];

for (const { menu, edit } of documents)
    test(`웹오피스 ${menu} — 편집하고 닫으면 드라이브에 저장되고 다시 열린다`, async ({
        page,
    }, testInfo) => {
        test.setTimeout(3 * 60_000);
        const text = unique('office');
        await openWorkspace(page, tenantBase('acme'));
        await page.getByRole('button', { name: 'New' }).click();
        const editor = await openEditor(page, () =>
            page.getByRole('menuitem', { name: menu }).click()
        );
        // docId=<소유자 번호>-<파일 번호>
        const seq = new URL(editor.url()).searchParams.get('docId')?.split('-')[1];

        await edit(editor);
        await editor.waitForTimeout(1000);
        await editor.keyboard.type(text, { delay: 60 });
        await editor.keyboard.press('Enter');
        await expect(editor.locator('body')).toContainText(text);
        // 저장 버튼이 없다 — '편집 중...' 이 사라지면 서버에 전달된 것이고, 탭을 닫으면 드라이브에 저장한다
        await expect(editor.locator('.message.saving')).toBeHidden();
        await editor.close();
        await expect
            .poll(
                () =>
                    savedText(page, `${tenantBase('acme')}/api/v1/files/${seq}/download`, testInfo),
                {
                    timeout: 60_000,
                }
            )
            .toContain(text);

        await page.reload();
        const reopened = await openEditor(page, () => row(page, menu).dblclick());
        await expect(reopened.locator('body')).toContainText(text);
        // 닫지 않고 끝내면 몇 분간 접속한 것으로 남아 시험판의 동시 접속 한도에 걸린다
        await reopened.close();
    });
