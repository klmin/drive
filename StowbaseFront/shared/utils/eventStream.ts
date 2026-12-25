export type ServerEvent = { event: string; data: string };

/** SSE 본문을 이벤트로 나눠 읽는다 — 조각이 이벤트·글자 중간에서 끊겨 와도 이어 붙인다. 끝맺지 못한 이벤트는 버린다 */
export async function* readEvents(stream: ReadableStream<Uint8Array>): AsyncGenerator<ServerEvent> {
    const reader = stream.getReader();
    const decoder = new TextDecoder();
    let buffer = '';
    try {
        for (;;) {
            const { done, value } = await reader.read();
            if (done) return;
            buffer += decoder.decode(value, { stream: true });
            const blocks = buffer.split('\n\n');
            buffer = blocks.pop() ?? '';
            for (const block of blocks) yield parseEvent(block);
        }
    } finally {
        reader.cancel().catch(() => {});
    }
}

const parseEvent = (block: string): ServerEvent => {
    let event = 'message';
    const data: string[] = [];
    for (const line of block.split('\n')) {
        if (line.startsWith('event:')) event = line.slice(6).trim();
        else if (line.startsWith('data:')) data.push(line.slice(5).replace(/^ /, ''));
    }
    return { event, data: data.join('\n') };
};
