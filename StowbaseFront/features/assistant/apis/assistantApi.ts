import type { Body, Ok, Schemas } from '@/types/api';
import api from '@/shared/utils/api';
import { body, isAxiosResponse } from '@/shared/utils/apiResponse';
import { readAnswer } from '@/features/assistant/utils/answerStream';

const BASE = 'assistant/conversations';

type Conversations = '/api/v1/assistant/conversations';
type Conversation = '/api/v1/assistant/conversations/{conversationSeq}';
type Turns = '/api/v1/assistant/conversations/{conversationSeq}/turns';

/** 목록 다음 페이지 — 직전 응답의 커서 */
export type ConversationCursor = Pick<Ok<Conversations, 'get'>, 'nextCursor' | 'nextCursorValue'>;

const stream = async <T>(url: string, data: unknown, onText: (text: string) => void) => {
    const res = await api.PostStream(url, data);
    return isAxiosResponse(res) ? readAnswer<T>(res.data, onText) : res;
};

/** 대화 만들기 + 첫 질문. scope: [{ ss, resourceSeq }]. 답변은 만들어지는 대로 onText 로 온다(찾기 결과는 오지 않는다) */
export const startConversation = (
    question: string,
    scope: Schemas['Scope'][],
    onText: (text: string) => void
) => stream<Ok<Conversations, 'post'>['data']>(`${BASE}/stream`, { question, scope }, onText);

/** 이어 묻기. criteria 를 주면 질문 없이 그 조건으로 다시 찾는다(칩 수정 — 서버가 LLM 없이 검증·검색) */
export const askInConversation = (
    conversationSeq: number,
    question: string | undefined,
    criteria: Body<Turns, 'post'>['criteria'],
    onText: (text: string) => void
) =>
    stream<Ok<Turns, 'post'>['data']>(
        `${BASE}/${conversationSeq}/turns/stream`,
        { question, criteria },
        onText
    );

/** 내 대화 목록(최근 순). cursor: { nextCursor, nextCursorValue } */
export const listConversations = async (cursor: ConversationCursor | null = null, size = 30) =>
    body(
        await api.Get<Ok<Conversations, 'get'>>(BASE, {
            params: {
                size,
                cursor: cursor?.nextCursor ?? undefined,
                cursorValue: cursor?.nextCursorValue ?? undefined,
            },
        })
    );

export const getConversation = async (conversationSeq: number) =>
    body(await api.Get<Ok<Conversation, 'get'>>(`${BASE}/${conversationSeq}`));

export const deleteConversation = async (conversationSeq: number) =>
    body(await api.Delete<Ok<Conversation, 'delete'>>(`${BASE}/${conversationSeq}`));
