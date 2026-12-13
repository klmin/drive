import api from '@/utils/api';

const BASE = 'assistant/conversations';

// 성공은 axios 응답 또는 본문, 실패는 응답 본문이 온다 — 본문({ code, message, data, ... })으로 맞춘다
const body = res => (res?.data?.code ? res.data : res);

/** 대화 만들기 + 첫 질문. scope: [{ ss, resourceSeq }] */
export const startConversation = async (question, scope = []) =>
    body(await api.Post(BASE, { question, scope }));

/** 이어 묻기 */
export const askInConversation = async (conversationSeq, question) =>
    body(await api.Post(`${BASE}/${conversationSeq}/turns`, { question }));

/** 내 대화 목록(최근 순). cursor: { nextCursor, nextCursorValue } */
export const listConversations = async (cursor = null, size = 30) =>
    body(
        await api.Get(BASE, {
            params: {
                size,
                cursor: cursor?.nextCursor ?? undefined,
                cursorValue: cursor?.nextCursorValue ?? undefined,
            },
        })
    );

export const getConversation = async conversationSeq =>
    body(await api.Get(`${BASE}/${conversationSeq}`));

export const deleteConversation = async conversationSeq =>
    body(await api.Delete(`${BASE}/${conversationSeq}`));
