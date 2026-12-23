import { expect, openWorkspace, rowMenu, test, textFile, unique, upload } from './support/app';
import { stateOf } from './support/accounts';

test.use({ storageState: stateOf('alice') });

// 스택에는 AI 제공자가 없다 — 설정과 요약 응답만 바꿔 화면의 상태 전환을 본다
test('글자를 읽는 중이면 다시 물어, 끝나면 요약 버튼이 나온다', async ({ page, problems }) => {
    test.slow(); // 10초 넘는 재조회 간격을 두 번 기다린다
    await page.route(/\/api\/v1\/config(\?|$)/, async route => {
        const res = await route.fetch();
        const json = await res.json();
        await route.fulfill({
            response: res,
            json: { ...json, data: { ...json.data, documentAiStatus: true } },
        });
    });
    let recognizing = true;
    let failing = false;
    let asked = 0;
    await page.route(/\/resources\/\d+\/summary/, route => {
        asked++;
        if (failing) return route.fulfill({ status: 502, body: '<html></html>' });
        const status = recognizing ? 'RECOGNIZING' : 'NOT_GENERATED';
        return route.fulfill({ json: { code: 200, message: 'ok', data: { status } } });
    });
    await openWorkspace(page);
    const name = `${unique('scan')}.txt`;
    await upload(page, textFile(name, 'x'));

    await rowMenu(page, name, '파일 정보');
    // 상세 패널은 넓은 화면용과 좁은 화면용이 함께 그려지고, 보이는 쪽은 접근성 트리에서 빠진다 — 보이는 글자로 찾는다
    const visible = (text: string | RegExp) =>
        page.getByText(text, { exact: true }).filter({ visible: true });
    await visible('AI 요약').click();
    await expect(visible(/글자를 읽고 있습니다/)).toBeVisible();

    // 다시 묻다가 한 번 실패해도 계속 기다린다
    failing = true;
    const before = asked;
    await expect.poll(() => asked, { timeout: 15_000 }).toBeGreaterThan(before);
    await expect(visible(/글자를 읽고 있습니다/)).toBeVisible();
    failing = false;
    recognizing = false;

    await expect(visible('AI 요약 만들기')).toBeVisible({
        timeout: 20_000,
    });
    const settled = asked;
    await page.waitForTimeout(16_000); // 끝난 뒤에는 더 묻지 않는다
    expect(asked).toBe(settled);
    problems.length = 0; // 일부러 낸 502
});
