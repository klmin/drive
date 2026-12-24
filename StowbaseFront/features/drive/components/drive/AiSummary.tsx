import { Box, CircularProgress, Stack, Typography } from '@mui/material';
import { useCallback, useEffect, useRef, useState } from 'react';
import { useTranslations } from 'use-intl';
import dayjs from 'dayjs';
import api from '@/shared/utils/api';
import palette from '@/shared/theme/palette';
import StyledButton from '@/shared/components/button/StyledButton';
import { body } from '@/shared/utils/apiResponse';
import type { Schemas } from '@/types/api';
import type { DriveRow } from '@/features/drive/components/drive/DriveRowCells';

type Summary = Schemas['ResourceSummaryResponse'];
type SummaryEnvelope = Schemas['ApiResponseResourceSummaryResponse'];

/** 요약을 만들 수 없는 상태 → 안내 문구 키 */
const UNAVAILABLE_MESSAGE = {
    RECOGNIZING: 'aiSummary.recognizing',
    UNSUPPORTED: 'aiSummary.unsupported',
    TOO_LARGE: 'aiSummary.tooLarge',
    EXTRACTION_FAILED: 'aiSummary.extractionFailed',
} as const;

/** 글자를 읽는 중(OCR)일 때 다시 묻는 간격 — 오래 걸리면 점점 늘린다 */
const RECOGNIZING_POLL_MS = { first: 10_000, max: 60_000 };

type UnavailableStatus = keyof typeof UNAVAILABLE_MESSAGE;

const isUnavailable = (status: Summary['status'] | undefined): status is UnavailableStatus =>
    status != null && status in UNAVAILABLE_MESSAGE;

type SummaryState =
    | { phase: 'loading' }
    | { phase: 'generating' }
    | { phase: 'idle' }
    | { phase: 'ready'; data: Summary }
    | { phase: 'unavailable'; status: UnavailableStatus }
    | { phase: 'error'; message?: string };

/** 실패 본문·성공 본문 모두 code·message·data 를 같은 자리에 둔다 */
type SummaryBody = { code?: number; message?: string; data?: Summary | null } | null | undefined;

/** 잠깐의 실패 — 응답 없음·프록시 오류 화면·서버 오류·요청 수 제한 */
const isTransient = (envelope: SummaryBody): boolean =>
    envelope?.code == null || envelope.code >= 500 || envelope.code === 429;

type AiSummaryProps = {
    selectedDrive: DriveRow;
};

/**
 * 상세 패널 "AI 요약" 탭 — 저장된 요약을 보여 주고, 없으면 사용자가 눌렀을 때만 만든다(본문이 외부 AI 로 나가므로 자동 생성하지 않는다).
 * 상태: loading(조회 중) · idle(요약 없음) · generating(생성 중) · ready · unavailable(글자 읽는 중·형식·크기·추출 실패) · error
 */
export default function AiSummary({ selectedDrive }: AiSummaryProps) {
    const t = useTranslations();
    const resourceSeq = selectedDrive?.resourceSeq;
    const ss = selectedDrive?.sharedByUserSeq ?? selectedDrive?.userSeq;
    const [state, setState] = useState<SummaryState>({ phase: 'loading' });
    // 다른 파일을 고른 뒤 늦게 도착한 응답은 버린다
    const requestKey = useRef<string | null>(null);

    const apply = useCallback((key: string | null, envelope: SummaryBody) => {
        if (requestKey.current !== key) return;
        if (envelope?.code !== 200) {
            setState({ phase: 'error', message: envelope?.message });
            return;
        }
        const data = envelope.data;
        if (data?.status === 'READY') setState({ phase: 'ready', data });
        else if (isUnavailable(data?.status))
            setState({ phase: 'unavailable', status: data.status });
        else setState({ phase: 'idle' });
    }, []);

    const load = useCallback(
        () =>
            api
                .Get<SummaryEnvelope>(`resources/${resourceSeq}/summary`, { params: { ss } })
                // 성공은 axios 응답, 실패는 응답 본문이 온다
                .then(res => body(res)),
        [resourceSeq, ss]
    );

    useEffect(() => {
        if (!resourceSeq) return;
        const key = `${resourceSeq}:${ss}`;
        requestKey.current = key;
        setState({ phase: 'loading' });
        load().then(envelope => apply(key, envelope));
    }, [resourceSeq, ss, load, apply]);

    // 글자를 다 읽으면 요약 버튼이 나오게 다시 묻는다. 잠깐의 실패는 넘기고 다음에 또 묻는다
    const recognizing = state.phase === 'unavailable' && state.status === 'RECOGNIZING';
    useEffect(() => {
        if (!recognizing) return;
        const key = requestKey.current;
        let active = true;
        let timer: ReturnType<typeof setTimeout>;
        const askAfter = (delay: number) => {
            timer = setTimeout(async () => {
                if (document.hidden) return askAfter(RECOGNIZING_POLL_MS.first);
                const envelope = await load();
                if (!active) return;
                if (!isTransient(envelope)) apply(key, envelope);
                askAfter(Math.min(delay * 1.5, RECOGNIZING_POLL_MS.max));
            }, delay);
        };
        askAfter(RECOGNIZING_POLL_MS.first);
        return () => {
            active = false;
            clearTimeout(timer);
        };
    }, [recognizing, load, apply]);

    const generate = async () => {
        const key = requestKey.current;
        setState({ phase: 'generating' });
        const res = await api.Post<SummaryEnvelope>(
            `resources/${resourceSeq}/summary?ss=${ss ?? ''}`,
            null
        );
        // 재발급 후 재시도면 axios 응답이 온다 — 본문으로 맞춘다
        apply(key, body(res));
    };

    if (state.phase === 'loading' || state.phase === 'generating') {
        return (
            <Stack alignItems="center" gap={2} mt={12}>
                <CircularProgress size={24} />
                {state.phase === 'generating' && (
                    <Typography variant="body7" color="text_60">
                        {t('aiSummary.generating')}
                    </Typography>
                )}
            </Stack>
        );
    }

    if (state.phase === 'unavailable') {
        return (
            <Typography variant="body7" color="text_60" textAlign="center" mt={12}>
                {t(UNAVAILABLE_MESSAGE[state.status])}
            </Typography>
        );
    }

    if (state.phase === 'ready') {
        const { summary, generatedAt, truncated } = state.data;
        return (
            <Stack gap={2}>
                <Box
                    sx={{
                        p: 2,
                        border: `1px solid ${palette.btn_border}`,
                        borderRadius: 1,
                        whiteSpace: 'pre-wrap',
                        wordBreak: 'break-word',
                        maxHeight: 'calc(100vh - 360px)',
                        overflowY: 'auto',
                    }}
                >
                    <Typography variant="body8" color="text_80" component="div">
                        {summary}
                    </Typography>
                </Box>
                {truncated && (
                    <Typography variant="body9" color="text_60">
                        {t('aiSummary.truncated')}
                    </Typography>
                )}
                <Typography variant="body9" color="text_60">
                    {t('aiSummary.generatedAt', {
                        date: dayjs(generatedAt).format('YYYY.MM.DD HH:mm'),
                    })}
                </Typography>
                <Typography variant="body9" color="text_60">
                    {t('aiSummary.disclaimer')}
                </Typography>
            </Stack>
        );
    }

    // idle · error — 요약 만들기
    return (
        <Stack alignItems="center" gap={2} mt={8}>
            <Typography variant="body7" color="text_60" textAlign="center">
                {state.phase === 'error'
                    ? state.message || t('aiSummary.failed')
                    : t('aiSummary.empty')}
            </Typography>
            <StyledButton
                color={'btn_point_bg'}
                variant="contained"
                size="mdall"
                onClick={generate}
            >
                <Typography variant={'body5'} color={'white'}>
                    {state.phase === 'error' ? t('aiSummary.retry') : t('aiSummary.generate')}
                </Typography>
            </StyledButton>
            <Typography variant="body9" color="text_60" textAlign="center">
                {t('aiSummary.notice')}
            </Typography>
        </Stack>
    );
}
