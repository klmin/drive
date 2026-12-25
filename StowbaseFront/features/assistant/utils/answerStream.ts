import { readEvents } from '@/shared/utils/eventStream';
import type { ApiFailure } from '@/shared/utils/apiResponse';

/** 답변을 받다가 끊김 — 서버는 끝까지 만들어 저장하므로 실패(`error`)와 다르게 안내한다 */
export const ANSWER_INTERRUPTED = 'ANSWER_INTERRUPTED';

/**
 * 답변 스트림을 끝까지 읽는다 — `delta` 의 글자는 onText 로, 돌려주는 값은 `done` 의 결과 또는 `error` 의 오류 본문.
 * 둘 다 없이 끊기면 {@link ANSWER_INTERRUPTED} 오류. 실패면 지금까지 받은 글자는 버릴 답이다.
 */
export async function readAnswer<T>(
    stream: ReadableStream<Uint8Array>,
    onText: (text: string) => void
): Promise<{ data: T } | ApiFailure> {
    try {
        for await (const { event, data } of readEvents(stream)) {
            if (event === 'delta') onText(JSON.parse(data).text);
            else if (event === 'done') return { data: JSON.parse(data) };
            else if (event === 'error') return JSON.parse(data);
        }
    } catch (e) {
        console.error(e);
    }
    return { result: false, code: 0, errorCode: ANSWER_INTERRUPTED };
}
