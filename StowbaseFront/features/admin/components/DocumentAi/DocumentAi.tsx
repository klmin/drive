import { FormControl, FormControlLabel, RadioGroup, Stack, Typography } from '@mui/material';
import Box from '@mui/material/Box';
import { useCallback, useEffect, useState } from 'react';
import { useTranslations } from 'use-intl';
import palette from '@/shared/theme/palette';
import api from '@/shared/utils/api';
import StyledButton from '@/shared/components/button/StyledButton';
import StyledRadioButton from '@/shared/components/button/StyledRadioButton';
import { useDialog } from '@/shared/provider/DialogProvider';
import { useSnackbarContext } from '@/shared/provider/SnackbarProvider';
import { body, isApiError } from '@/shared/utils/apiResponse';
import type { Schemas } from '@/types/api';

/** 상태별 파일 수 표시 순서 */
const STATUSES = ['PENDING', 'EXTRACTED', 'INDEXED', 'FAILED', 'UNSUPPORTED', 'TOO_LARGE'];

/**
 * 관리자 "문서 AI" — 테넌트 opt-in(기본 꺼짐), 기존 파일 색인(백필), 상태별 파일 수.
 * 서버에 LLM 이 없으면(llmAvailable=false) 본문 검색만 된다고 안내한다.
 */
type DocumentAiProps = {
    loading: boolean;
    setLoading: (loading: boolean) => void;
};

export default function DocumentAi({ loading, setLoading }: DocumentAiProps) {
    const t = useTranslations();
    const { openDialog } = useDialog();
    const { showSnackbar } = useSnackbarContext();
    const [info, setInfo] = useState<Schemas['DocumentAiStatusResponse'] | null>(null);
    const [enabled, setEnabled] = useState('false');

    const load = useCallback(async () => {
        const res = await api.Get<Schemas['ApiResponseDocumentAiStatusResponse']>(
            'admins/document-ai',
            {}
        );
        if (!isApiError(res) && res?.status === 200) {
            const data = res.data.data;
            setInfo(data ?? null);
            setEnabled(String(data?.enabled === true));
            setLoading(!loading);
        }
        // eslint-disable-next-line react-hooks/exhaustive-deps
    }, []);

    useEffect(() => {
        load();
    }, [load]);

    const save = () =>
        openDialog('alert', {
            title: t('adminDocumentAi.saveConfirmTitle'),
            description: t(
                enabled === 'true'
                    ? info?.llmAvailable
                        ? 'adminDocumentAi.enableConfirm'
                        : 'adminDocumentAi.enableSearchOnlyConfirm'
                    : 'adminDocumentAi.disableConfirm'
            ),
            onClick: async () => {
                const res = await api.Put('admins/document-ai', { enabled: enabled === 'true' });
                const saved = !isApiError(res) && res?.status === 200;
                showSnackbar(
                    t(saved ? 'adminSetting.save.success' : 'adminSetting.save.fail'),
                    saved ? 'success' : 'error'
                );
                await load();
            },
        });

    const backfill = () =>
        openDialog('alert', {
            title: t('adminDocumentAi.backfill'),
            description: t('adminDocumentAi.backfillConfirm'),
            onClick: async () => {
                const res = body(
                    await api.Post<Schemas['ApiResponseVoid']>('admins/document-ai/backfill', null)
                );
                const started = !isApiError(res) && res?.code === 200;
                showSnackbar(
                    t(started ? 'adminDocumentAi.backfillStarted' : 'adminSetting.save.fail'),
                    started ? 'success' : 'error'
                );
            },
        });

    const loaded = info !== null;
    const card = {
        border: `1px solid ${palette.control_border_normal}`,
        borderRadius: 2,
        p: 6,
        background: palette.white,
    };

    return (
        <Box
            id={'general-container'}
            sx={{
                maxWidth: 840,
                width: '100%',
                display: 'flex',
                flexDirection: 'column',
                gap: 4,
                pt: { md: 'calc(32px + 30px + 32px + 16px)', xs: '87px' },
            }}
        >
            <Typography
                variant="body5"
                color={'text_80'}
                sx={{ whiteSpace: 'pre-line', pl: { md: 2 } }}
            >
                {t('adminDocumentAi.description')}
            </Typography>

            {info && !info.llmAvailable && (
                <Typography variant="body7" color="text_60" sx={{ pl: { md: 2 } }}>
                    {t('adminDocumentAi.searchOnly')}
                </Typography>
            )}

            <Box sx={card}>
                <Stack spacing={0.5} sx={{ mb: 3 }}>
                    <Typography variant="body3" color="text_80">
                        {t('adminDocumentAi.field')}
                    </Typography>
                    <Typography variant="body7" color="text_60">
                        {t('adminDocumentAi.fieldDesc')}
                    </Typography>
                </Stack>
                <FormControl disabled={!loaded} sx={loaded ? undefined : { opacity: 0.6 }}>
                    <RadioGroup
                        name={'document-ai'}
                        value={enabled}
                        onChange={e => setEnabled(e.target.value)}
                        sx={{ gap: 1.5, py: 3 }}
                    >
                        {['true', 'false'].map(value => (
                            <FormControlLabel
                                key={value}
                                value={value}
                                control={<StyledRadioButton />}
                                label={
                                    <Typography variant="body5" color="text_80">
                                        {t(
                                            value === 'true'
                                                ? 'common.status.enabled'
                                                : 'common.status.disabled'
                                        )}
                                    </Typography>
                                }
                            />
                        ))}
                    </RadioGroup>
                </FormControl>
                <Stack alignItems={'flex-end'}>
                    <StyledButton
                        color={'btn_point_bg'}
                        variant="contained"
                        disabled={!loaded}
                        onClick={save}
                        sx={{ px: { xs: '29.5px', md: 2 }, minWidth: 80 }}
                    >
                        <Typography variant={'body9'} color={'white'}>
                            {t('common.button.save')}
                        </Typography>
                    </StyledButton>
                </Stack>
            </Box>

            {loaded && info?.enabled && (
                <Box sx={card}>
                    <Stack spacing={0.5} sx={{ mb: 3 }}>
                        <Typography variant="body3" color="text_80">
                            {t('adminDocumentAi.documents')}
                        </Typography>
                        <Typography variant="body7" color="text_60">
                            {t('adminDocumentAi.documentsDesc')}
                        </Typography>
                    </Stack>
                    <Stack direction="row" flexWrap="wrap" gap={4} sx={{ py: 2 }}>
                        {STATUSES.map(status => (
                            <Stack key={status} sx={{ minWidth: 96 }}>
                                <Typography variant="body9" color="text_60">
                                    {t(`adminDocumentAi.status.${status}`)}
                                </Typography>
                                <Typography variant="body3" color="text_80">
                                    {(info?.documents?.[status] ?? 0).toLocaleString()}
                                </Typography>
                            </Stack>
                        ))}
                    </Stack>
                    <Stack alignItems={'flex-end'}>
                        <StyledButton
                            color={'btn_point_bg'}
                            variant="contained"
                            onClick={backfill}
                            sx={{ px: 2, minWidth: 80 }}
                        >
                            <Typography variant={'body9'} color={'white'}>
                                {t('adminDocumentAi.backfill')}
                            </Typography>
                        </StyledButton>
                    </Stack>
                </Box>
            )}
        </Box>
    );
}
