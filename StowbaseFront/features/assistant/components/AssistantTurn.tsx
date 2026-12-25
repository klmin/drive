import type { ReactNode } from 'react';
import { Box, Stack, Typography } from '@mui/material';
import { useTranslations } from 'use-intl';
import palette from '@/shared/theme/palette';
import AssistantSources from '@/features/assistant/components/AssistantSources';
import AssistantFiles from '@/features/assistant/components/AssistantFiles';
import CriteriaChips from '@/features/assistant/components/CriteriaChips';
import type { AssistantSource } from '@/features/assistant/components/AssistantSources';
import type { AssistantFile } from '@/features/assistant/components/AssistantFiles';
import type { AssistantCriteria } from '@/features/assistant/utils/assistantCriteria';
import type { Schemas } from '@/types/api';

export type AssistantTurnItem = Schemas['AssistantTurnResponse'];
type TurnStatus = NonNullable<AssistantTurnItem['status']>;

type AssistantTurnProps = {
    turn: AssistantTurnItem;
    scoped: boolean;
    busy: boolean;
    onOpenSource: (source: AssistantSource) => void;
    onOpenFile: (file: AssistantFile) => void;
    onCriteriaChange: (criteria: AssistantCriteria) => void;
};

const bubble = {
    px: 2,
    py: 1.5,
    borderRadius: 2,
    maxWidth: '85%',
    whiteSpace: 'pre-wrap',
    wordBreak: 'break-word',
};

/** 답변 말풍선 — 만들어지는 중인 답변도 같은 모양으로 보여 준다 */
export const AnswerBubble = ({ children }: { children: ReactNode }) => (
    <Stack
        gap={1.5}
        sx={{ ...bubble, alignSelf: 'flex-start', border: `1px solid ${palette.btn_border}` }}
    >
        {children}
    </Stack>
);

const STATUS_MESSAGE: Partial<Record<TurnStatus, string>> = {
    SCOPE_UNAVAILABLE: 'assistant.scopeUnavailable',
    NO_SOURCES: 'assistant.noSources',
};

/**
 * 한 턴 — 질문 말풍선 + 답변.
 * 묻기(ANSWERED·NO_SOURCES): 답변·출처. 찾기(FILES): 조건 칩 + 파일 목록 — 칩을 고치면 onCriteriaChange 로 다시 찾는다.
 * busy 면 칩은 보기만(답을 기다리는 중).
 */
export default function AssistantTurn({
    turn,
    scoped,
    busy,
    onOpenSource,
    onOpenFile,
    onCriteriaChange,
}: AssistantTurnProps) {
    const t = useTranslations();
    const files = turn.status === 'FILES';
    // 칩으로 다시 찾은 턴은 질문이 비어 있다 — 보낼 때와 같은 문구로, 조건은 아래 칩이 보여 준다
    const researched = files && !turn.question;
    const statusMessage = turn.status ? STATUS_MESSAGE[turn.status] : undefined;
    return (
        <Stack gap={1.5}>
            <Box sx={{ ...bubble, alignSelf: 'flex-end', bgcolor: palette.menu_item_selected_bg }}>
                <Typography variant="body8" color="text_100" component="div">
                    {researched ? t('assistant.criteriaChanged') : turn.question}
                </Typography>
            </Box>
            <AnswerBubble>
                {turn.status === 'ANSWERED' && (
                    <Typography variant="body8" color="text_80" component="div">
                        {turn.answer}
                    </Typography>
                )}
                {statusMessage && (
                    <Typography variant="body7" color="text_60" component="p">
                        {t(statusMessage)}
                    </Typography>
                )}
                {files && turn.criteria && (
                    <>
                        <CriteriaChips
                            criteria={turn.criteria}
                            disabled={busy}
                            onChange={onCriteriaChange}
                        />
                        <AssistantFiles
                            files={turn.files}
                            criteria={turn.criteria}
                            scoped={scoped}
                            onOpen={onOpenFile}
                        />
                    </>
                )}
                <AssistantSources sources={turn.sources} onOpen={onOpenSource} />
                {/* 후속 질문을 다르게 알아들었으면 사용자가 바로 알 수 있게 — 찾기는 칩이 그 역할 */}
                {!files && turn.searchQuestion && turn.searchQuestion !== turn.question && (
                    <Typography variant="body9" color="text_40">
                        {t('assistant.searchedAs', { question: turn.searchQuestion })}
                    </Typography>
                )}
            </AnswerBubble>
        </Stack>
    );
}
