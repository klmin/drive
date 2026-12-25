// features/assistant/utils/answerStream — 답변 SSE 를 글자·결과·오류로 읽는 규칙
import test from 'node:test';
import assert from 'node:assert/strict';
import { register } from 'node:module';

register('./support/hooks.mjs', import.meta.url);
const { readAnswer, ANSWER_INTERRUPTED } = await import('@/features/assistant/utils/answerStream');

const event = (name, data) => `event: ${name}\ndata: ${JSON.stringify(data)}\n\n`;

/** size 바이트씩 끊어 보낸다 */
const streamOf = (text, size = Infinity) => {
    const bytes = new TextEncoder().encode(text);
    return new ReadableStream({
        start(controller) {
            for (let i = 0; i < bytes.length; i += size) {
                controller.enqueue(bytes.slice(i, i + size));
            }
            controller.close();
        },
    });
};

const read = async stream => {
    const texts = [];
    return { result: await readAnswer(stream, text => texts.push(text)), texts };
};

test('글자를 순서대로 넘기고 done 의 결과를 돌려준다 — 한글 글자 중간에서 끊겨 와도 같다', async () => {
    const body =
        event('delta', { text: '첫 줄\n\n' }) +
        event('delta', { text: '둘째 [1]' }) +
        event('done', { turnSeq: 7 });
    for (const size of [Infinity, 1, 5]) {
        const { result, texts } = await read(streamOf(body, size));
        assert.deepEqual(texts, ['첫 줄\n\n', '둘째 [1]']);
        assert.deepEqual(result, { data: { turnSeq: 7 } });
    }
});

test('찾기 결과처럼 글자 없이 done 만 와도 된다', async () => {
    const { result, texts } = await read(streamOf(event('done', { status: 'FILES' })));
    assert.deepEqual(texts, []);
    assert.deepEqual(result, { data: { status: 'FILES' } });
});

test('도중 오류는 오류 본문을 돌려준다', async () => {
    const error = { result: false, code: 502, errorCode: 'DOCUMENT_AI_006', message: 'no' };
    const { result } = await read(streamOf(event('delta', { text: '가' }) + event('error', error)));
    assert.deepEqual(result, error);
});

test('done 없이 끊기거나 읽다가 실패하면 서버 오류와 구분되는 오류', async () => {
    const cut = event('delta', { text: '가' }) + 'event: done\ndata: {"turn';
    assert.equal((await read(streamOf(cut))).result.errorCode, ANSWER_INTERRUPTED);

    const broken = new ReadableStream({
        pull(controller) {
            controller.error(new Error('network'));
        },
    });
    const original = console.error;
    console.error = () => {};
    try {
        assert.equal((await read(broken)).result.errorCode, ANSWER_INTERRUPTED);
    } finally {
        console.error = original;
    }
});
