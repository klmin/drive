import { Box, CircularProgress, Link, Stack, Typography } from '@mui/material';
import Image from '@/shared/components/Image';
import { useCallback, useEffect, useRef, useState } from 'react';
import { useTranslations } from 'use-intl';
import api from '@/shared/utils/api';
import palette from '@/shared/theme/palette';
import StyledButton from '@/shared/components/button/StyledButton';
import { getFileByFileType, getItemExt } from '@/shared/constants/FILES';
import { getResourceDetail } from '@/features/drive/apis/resourceApi';
import { useDrivePreview } from '@/features/drive/hooks/useDrivePreview';
import { useSnackbarContext } from '@/shared/provider/SnackbarProvider';
import { body, isApiError } from '@/shared/utils/apiResponse';
import type { Schemas } from '@/types/api';
import type { DriveRow } from '@/features/drive/components/drive/DriveRowCells';

type SimilarFile = Schemas['Item'];
type SimilarStatus = Schemas['ResourceSimilarResponse']['status'];

/** 비교할 수 없는 상태 → 안내 문구 키 */
const UNAVAILABLE_MESSAGE: Partial<Record<NonNullable<SimilarStatus>, string>> = {
    NOT_INDEXED: 'aiSimilar.notIndexed',
    UNSUPPORTED: 'aiSimilar.unsupported',
    TOO_LARGE: 'aiSimilar.tooLarge',
    EXTRACTION_FAILED: 'aiSimilar.extractionFailed',
};

type SimilarState =
    | { phase: 'loading' }
    | { phase: 'ready'; files: SimilarFile[] }
    | { phase: 'unavailable'; status: SimilarStatus | undefined }
    | { phase: 'error'; message?: string };

type AiSimilarProps = {
    selectedDrive: DriveRow;
};

/** 이 이상이면 사실상 같은 내용(사본·다른 이름으로 저장) */
const SAME_CONTENT = 0.99;

/**
 * 상세 패널 "유사 문서" 탭 — 내가 볼 수 있는 파일 중 내용이 비슷한 문서. 색인된 벡터만 비교해 외부 AI 호출이 없으므로 탭을 열면 바로 조회한다.
 * 상태: loading · ready · unavailable(색인 전·형식·크기·추출 실패) · error
 */
export default function AiSimilar({ selectedDrive }: AiSimilarProps) {
    const t = useTranslations();
    const { showSnackbar } = useSnackbarContext();
    const { handlePreview } = useDrivePreview({ t });
    const resourceSeq = selectedDrive?.resourceSeq;
    const ss = selectedDrive?.sharedByUserSeq ?? selectedDrive?.userSeq;
    const [state, setState] = useState<SimilarState>({ phase: 'loading' });
    // 다른 파일을 고른 뒤 늦게 도착한 응답은 버린다
    const requestKey = useRef<string | null>(null);

    const load = useCallback(() => {
        if (!resourceSeq) return;
        const key = `${resourceSeq}:${ss}`;
        requestKey.current = key;
        setState({ phase: 'loading' });
        api.Get<Schemas['ApiResponseResourceSimilarResponse']>(`resources/${resourceSeq}/similar`, {
            params: { ss },
        }).then(res => {
            if (requestKey.current !== key) return;
            // 성공은 axios 응답, 실패는 응답 본문이 온다
            const envelope = body(res);
            if (isApiError(envelope) || envelope?.code !== 200) {
                setState({ phase: 'error', message: envelope?.message });
                return;
            }
            const data = envelope.data;
            setState(
                data?.status === 'READY'
                    ? { phase: 'ready', files: data.files ?? [] }
                    : { phase: 'unavailable', status: data?.status }
            );
        });
    }, [resourceSeq, ss]);

    useEffect(load, [load]);

    const open = async (file: SimilarFile) => {
        const detail = await getResourceDetail(file.resourceSeq, { ss: file.userSeq });
        if (!detail) {
            showSnackbar(t('aiSimilar.openFailed'), 'error');
            return;
        }
        handlePreview(detail);
    };

    if (state.phase === 'loading') {
        return (
            <Stack alignItems="center" mt={12}>
                <CircularProgress size={24} />
            </Stack>
        );
    }

    if (state.phase === 'error') {
        return (
            <Stack alignItems="center" gap={2} mt={8}>
                <Typography variant="body7" color="text_60" textAlign="center">
                    {state.message || t('aiSimilar.failed')}
                </Typography>
                <StyledButton
                    color={'btn_point_bg'}
                    variant="contained"
                    size="mdall"
                    onClick={load}
                >
                    <Typography variant={'body5'} color={'white'}>
                        {t('aiSimilar.retry')}
                    </Typography>
                </StyledButton>
            </Stack>
        );
    }

    if (state.phase === 'unavailable' || state.files.length === 0) {
        return (
            <Typography variant="body7" color="text_60" textAlign="center" mt={12}>
                {t(
                    (state.phase === 'unavailable' && state.status
                        ? UNAVAILABLE_MESSAGE[state.status]
                        : undefined) ?? 'aiSimilar.empty'
                )}
            </Typography>
        );
    }

    return (
        <Stack gap={2}>
            <Stack component="ul" gap={1} sx={{ m: 0, p: 0, listStyle: 'none' }}>
                {state.files.map(file => (
                    <li key={`${file.userSeq}:${file.resourceSeq}`}>
                        <Link
                            component="button"
                            underline="none"
                            onClick={() => open(file)}
                            sx={{
                                width: '100%',
                                display: 'flex',
                                alignItems: 'center',
                                gap: 1,
                                px: 1.5,
                                py: 1,
                                border: `1px solid ${palette.btn_border}`,
                                borderRadius: 1,
                                textAlign: 'left',
                            }}
                        >
                            <Image
                                src={
                                    getFileByFileType(getItemExt({ resourceName: file.name }))?.src
                                }
                                alt=""
                                width={18}
                                height={18}
                            />
                            <Typography
                                variant="body8"
                                color="text_80"
                                sx={{
                                    flex: 1,
                                    overflow: 'hidden',
                                    textOverflow: 'ellipsis',
                                    whiteSpace: 'nowrap',
                                }}
                            >
                                {file.name}
                            </Typography>
                            <Box component="span" sx={{ flexShrink: 0 }}>
                                <Typography variant="body9" color="text_60">
                                    {file.similarity >= SAME_CONTENT
                                        ? t('aiSimilar.sameContent')
                                        : t('aiSimilar.similarity', {
                                              percent: Math.round(file.similarity * 100),
                                          })}
                                </Typography>
                            </Box>
                        </Link>
                    </li>
                ))}
            </Stack>
            <Typography variant="body9" color="text_60">
                {t('aiSimilar.notice')}
            </Typography>
        </Stack>
    );
}
