import { Box, Stack, Typography } from '@mui/material';
import { useTranslations } from 'next-intl';
import palette from '@/theme/palette';
import AssistantSources from '@/components/views/assistant/AssistantSources';

const bubble = {
    px: 2,
    py: 1.5,
    borderRadius: 2,
    maxWidth: '85%',
    whiteSpace: 'pre-wrap',
    wordBreak: 'break-word',
};

/** 한 턴 — 질문 말풍선 + 답변(상태별 문구, 출처) */
export default function AssistantTurn({ turn, onOpenSource }) {
    const t = useTranslations();
    return (
        <Stack gap={1.5}>
            <Box sx={{ ...bubble, alignSelf: 'flex-end', bgcolor: palette.menu_item_selected_bg }}>
                <Typography variant="body8" color="text_100" component="div">
                    {turn.question}
                </Typography>
            </Box>
            <Stack
                gap={1.5}
                sx={{
                    ...bubble,
                    alignSelf: 'flex-start',
                    border: `1px solid ${palette.btn_border}`,
                }}
            >
                {turn.status === 'ANSWERED' ? (
                    <Typography variant="body8" color="text_80" component="div">
                        {turn.answer}
                    </Typography>
                ) : (
                    <Typography variant="body7" color="text_60" component="p">
                        {t(
                            turn.status === 'SCOPE_UNAVAILABLE'
                                ? 'assistant.scopeUnavailable'
                                : 'assistant.noSources'
                        )}
                    </Typography>
                )}
                <AssistantSources sources={turn.sources} onOpen={onOpenSource} />
                {/* 후속 질문을 다르게 알아들었으면 사용자가 바로 알 수 있게 */}
                {turn.searchQuestion && turn.searchQuestion !== turn.question && (
                    <Typography variant="body9" color="text_40">
                        {t('assistant.searchedAs', { question: turn.searchQuestion })}
                    </Typography>
                )}
            </Stack>
        </Stack>
    );
}
