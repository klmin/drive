import { Box, CircularProgress, Stack, Typography } from '@mui/material';
import { useEffect, useRef, useState } from 'react';
import { useTranslations } from 'use-intl';
import StyledButton from '@/shared/components/button/StyledButton';
import palette from '@/shared/theme/palette';
import { errorCodeOf, isApiError } from '@/shared/utils/apiResponse';
import { summarizeChanges } from '@/features/drive/apis/versionApi';
import type { Version } from '@/features/drive/apis/versionApi';
import { malwareErrorMessage } from '@/features/drive/utils/malware';

type State =
    | { phase: 'idle' }
    | { phase: 'generating' }
    | { phase: 'ready'; summary: string; partial: boolean }
    | { phase: 'error'; message: string };

type VersionChangeSummaryProps = {
    before: Version;
    after: Version;
    ss?: number;
};

/** 바뀐 점의 AI 요약 — 바뀐 글이 외부 AI 로 나가므로 사용자가 눌렀을 때만 만든다 */
export default function VersionChangeSummary({ before, after, ss }: VersionChangeSummaryProps) {
    const t = useTranslations();
    const [state, setState] = useState<State>({ phase: 'idle' });
    const request = useRef<AbortController | null>(null);

    useEffect(() => () => request.current?.abort(), []);

    const generate = async () => {
        const current = new AbortController();
        request.current = current;
        setState({ phase: 'generating' });
        const res = await summarizeChanges(before, after, ss, current.signal);
        if (current.signal.aborted) return;
        const data = isApiError(res) ? null : res?.data;
        // 그 사이 새 버전이 저장되면 화면에 보이는 것과 다른 버전을 요약한 것이다
        if (
            data &&
            (data.fromVersion !== before.versionNumber || data.toVersion !== after.versionNumber)
        ) {
            setState({ phase: 'error', message: t('versionCompare.outdated') });
        } else if (data?.summary) {
            setState({ phase: 'ready', summary: data.summary, partial: data.partial });
        } else {
            const busy = isApiError(res) && res.code === 429;
            setState({
                phase: 'error',
                message:
                    malwareErrorMessage(errorCodeOf(res), t) ??
                    t(busy ? 'versionCompare.busy' : 'versionSummary.failed'),
            });
        }
    };

    const note = (text: string) => (
        <Typography variant="body9" color="text_60">
            {text}
        </Typography>
    );

    if (state.phase === 'generating') {
        return (
            <Stack direction="row" alignItems="center" gap={1.5} role="status">
                <CircularProgress size={16} />
                {note(t('versionSummary.generating'))}
            </Stack>
        );
    }

    if (state.phase === 'ready') {
        return (
            <Stack gap={1}>
                <Box
                    sx={{
                        p: 2,
                        borderRadius: 1,
                        background: palette.table_header_bg,
                        whiteSpace: 'pre-wrap',
                        wordBreak: 'break-word',
                    }}
                >
                    <Typography variant="body8" color="text_80" component="div">
                        {state.summary}
                    </Typography>
                </Box>
                {state.partial && note(t('versionSummary.partial'))}
                {note(t('versionSummary.disclaimer'))}
            </Stack>
        );
    }

    return (
        <Stack alignItems="flex-start" gap={1}>
            {state.phase === 'error' && (
                <Typography variant="body8" color="text_80" role="alert">
                    {state.message}
                </Typography>
            )}
            <StyledButton color="btn_point_bg" variant="contained" size="mdall" onClick={generate}>
                <Typography variant="body5" color="white">
                    {t(
                        state.phase === 'error' ? 'versionSummary.retry' : 'versionSummary.generate'
                    )}
                </Typography>
            </StyledButton>
            {note(t('versionSummary.notice'))}
        </Stack>
    );
}
