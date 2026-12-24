import type { Body, Ok, Schemas } from '@/types/api';
import api from '@/shared/utils/api';
import { body } from '@/shared/utils/apiResponse';

const BASE = 'assistant/conversations';

type Conversations = '/api/v1/assistant/conversations';
type Conversation = '/api/v1/assistant/conversations/{conversationSeq}';
type Turns = '/api/v1/assistant/conversations/{conversationSeq}/turns';

/** 목록 다음 페이지 — 직전 응답의 커서 */
export type ConversationCursor = Pick<Ok<Conversations, 'get'>, 'nextCursor' | 'nextCursorValue'>;

/** 대화 만들기 + 첫 질문. scope: [{ ss, resourceSeq }] */
export const startConversation = async (question: string, scope: Schemas['Scope'][] = []) =>
    body(await api.Post<Ok<Conversations, 'post'>>(BASE, { question, scope }));

/** 이어 묻기. criteria 를 주면 질문 없이 그 조건으로 다시 찾는다(칩 수정 — 서버가 LLM 없이 검증·검색) */
export const askInConversation = async (
    conversationSeq: number,
    question: string | undefined,
    criteria: Body<Turns, 'post'>['criteria'] = undefined
) =>
    body(
        await api.Post<Ok<Turns, 'post'>>(`${BASE}/${conversationSeq}/turns`, {
            question,
            criteria,
        })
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
