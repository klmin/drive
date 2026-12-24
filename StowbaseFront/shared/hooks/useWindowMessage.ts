import { useEffect } from 'react';
import type { WindowMessage } from '@/shared/constants/events';

/**
 * 같은 창이 `window.postMessage` 로 보낸 신호를 받는다. expectedMessage 가 없으면 모든 메시지.
 * callback 이 바뀌면 다시 등록하므로 매 렌더 새 함수를 넘겨도 동작은 같다.
 */
function useWindowMessage(
    callback: (data: unknown, event: MessageEvent) => unknown,
    expectedMessage?: WindowMessage
): void {
    useEffect(() => {
        const receiveMessage = async (event: MessageEvent) => {
            if (!event || !event.data) return;
            // 같은 창이 보낸 신호만(stowbase_reload·quota_reload 는 window.postMessage 로 자기 자신에게 보낸다) —
            // 다른 출처의 창(iframe·opener)이 목록·용량 새로고침을 일으키지 못하게
            if (event.origin !== window.location.origin) return;
            if (!expectedMessage || event.data === expectedMessage) {
                await callback(event.data, event);
            }
        };

        window.addEventListener('message', receiveMessage);

        return () => {
            window.removeEventListener('message', receiveMessage);
        };
    }, [callback, expectedMessage]);
}

export default useWindowMessage;
