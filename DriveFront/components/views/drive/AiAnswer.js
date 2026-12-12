import { Box, CircularProgress, Link, Stack, Typography } from '@mui/material';
import { useEffect, useRef, useState } from 'react';
import { useTranslations } from 'next-intl';
import api from '@/utils/api';
import palette from '@/theme/palette';
import StyledButton from '@/components/common/button/StyledButton';
import { getResourceDetail } from '@/apis/resourceApi';
import { useDrivePreview } from '@/hooks/useDrivePreview';
import { useSnackbarContext } from '@/provider/SnackbarProvider';

/**
 * 검색 결과 위 "AI 에게 묻기" — 검색어를 질문으로 보내 내가 볼 수 있는 문서에서 찾은 답과 출처를 보여 준다.
 * 근거 본문이 외부 AI 로 나가므로 사용자가 눌렀을 때만 묻는다. 출처를 누르면 그 파일을 연다.
 * 상태: idle · asking · answered · empty(근거 없음) · error
 */
export default function AiAnswer({ question }) {
    const t = useTranslations();
    const { showSnackbar } = useSnackbarContext();
    const { handlePreview } = useDrivePreview({ t });
    const [state, setState] = useState({ phase: 'idle' });
    // 검색어가 바뀐 뒤 늦게 도착한 답은 버린다
    const asked = useRef(question);

    useEffect(() => {
        asked.current = question;
        setState({ phase: 'idle' });
    }, [question]);

    const ask = async () => {
        const current = question;
        setState({ phase: 'asking' });
        const body = await api.Post('document-ai/questions', { question: current });
        if (asked.current !== current) return;
        if (body?.code !== 200) {
            setState({ phase: 'error', message: body?.message });
            return;
        }
        setState(
            body.data?.status === 'ANSWERED'
                ? { phase: 'answered', data: body.data }
                : { phase: 'empty' }
        );
    };

    const openSource = async source => {
        const detail = await getResourceDetail(source.resourceSeq, { ss: source.ss });
        if (!detail) {
            showSnackbar(t('aiAnswer.openFailed'), 'error');
            return;
        }
        handlePreview(detail);
    };

    return (
        <Box
            sx={{
                mb: 3,
                p: 2,
                border: `1px solid ${palette.btn_border}`,
                borderRadius: 1,
            }}
        >
            <Stack direction="row" alignItems="center" justifyContent="space-between" gap={2}>
                <Typography variant="body6" color="text_80" noWrap>
                    {t('aiAnswer.title', { question })}
                </Typography>
                {(state.phase === 'idle' || state.phase === 'error') && (
                    <StyledButton
                        color={'btn_point_bg'}
                        variant="contained"
                        size="mdall"
                        onClick={ask}
                    >
                        <Typography variant={'body5'} color={'white'} noWrap>
                            {state.phase === 'error' ? t('aiAnswer.retry') : t('aiAnswer.ask')}
                        </Typography>
                    </StyledButton>
                )}
            </Stack>

            {state.phase === 'idle' && (
                <Typography variant="body9" color="text_60" mt={1} component="p">
                    {t('aiAnswer.notice')}
                </Typography>
            )}
            {state.phase === 'asking' && (
                <Stack direction="row" alignItems="center" gap={1.5} mt={2}>
                    <CircularProgress size={18} />
                    <Typography variant="body7" color="text_60">
                        {t('aiAnswer.asking')}
                    </Typography>
                </Stack>
            )}
            {state.phase === 'error' && (
                <Typography variant="body7" color="text_60" mt={1} component="p">
                    {state.message || t('aiAnswer.failed')}
                </Typography>
            )}
            {state.phase === 'empty' && (
                <Typography variant="body7" color="text_60" mt={2} component="p">
                    {t('aiAnswer.noSources')}
                </Typography>
            )}
            {state.phase === 'answered' && (
                <Stack gap={1.5} mt={2} sx={{ maxHeight: 320, overflowY: 'auto' }}>
                    <Typography
                        variant="body8"
                        color="text_80"
                        component="div"
                        sx={{ whiteSpace: 'pre-wrap', wordBreak: 'break-word' }}
                    >
                        {state.data.answer}
                    </Typography>
                    {/* '자료에 없음' 답변은 인용한 근거가 없어 출처도 없다 */}
                    {state.data.sources.length > 0 && (
                        <Typography variant="body9" color="text_60">
                            {t('aiAnswer.sources')}
                        </Typography>
                    )}
                    {/* 번호는 답변 본문의 [n] 표기와 같게 직접 그린다 — 목록 마커는 좁은 패딩에서 잘린다 */}
                    <Stack component="ol" gap={0.5} sx={{ m: 0, p: 0, listStyle: 'none' }}>
                        {state.data.sources.map(source => (
                            <li key={source.no}>
                                <Link
                                    component="button"
                                    type="button"
                                    underline="hover"
                                    onClick={() => openSource(source)}
                                    sx={{ textAlign: 'left' }}
                                >
                                    <Typography variant="body8" color="text_80" component="span">
                                        {`[${source.no}] `}
                                        {source.name}
                                        {source.pageNo != null &&
                                            ` · ${t('aiAnswer.page', { page: source.pageNo })}`}
                                    </Typography>
                                </Link>
                                <Typography
                                    variant="body9"
                                    color="text_60"
                                    component="p"
                                    sx={{ wordBreak: 'break-word' }}
                                >
                                    {source.snippet}
                                </Typography>
                            </li>
                        ))}
                    </Stack>
                    <Typography variant="body9" color="text_60">
                        {t('aiAnswer.disclaimer')}
                    </Typography>
                </Stack>
            )}
        </Box>
    );
}
