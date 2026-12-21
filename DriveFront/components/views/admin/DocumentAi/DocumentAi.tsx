import { FormControl, FormControlLabel, RadioGroup, Stack, Typography } from '@mui/material';
import Box from '@mui/material/Box';
import { useCallback, useEffect, useState } from 'react';
import { useTranslations } from 'next-intl';
import palette from '@/theme/palette';
import api from '@/utils/api';
import StyledButton from '@/components/common/button/StyledButton';
import StyledRadioButton from '@/components/common/button/StyledRadioButton';
import { useDialog } from '@/provider/DialogProvider';
import { useSnackbarContext } from '@/provider/SnackbarProvider';

/** 상태별 파일 수 표시 순서 */
const STATUSES = ['PENDING', 'EXTRACTED', 'INDEXED', 'FAILED', 'UNSUPPORTED', 'TOO_LARGE'];

/**
 * 관리자 "문서 AI" — 테넌트 opt-in(기본 꺼짐), 기존 파일 색인(백필), 상태별 파일 수.
 * 서버에서 꺼져 있으면(available=false) 안내만 보이고 설정은 막는다.
 */
export default function DocumentAi({ loading, setLoading }) {
    const t = useTranslations();
    const { openDialog } = useDialog();
    const { showSnackbar } = useSnackbarContext();
    const [info, setInfo] = useState(null);
    const [enabled, setEnabled] = useState('false');

    const load = useCallback(async () => {
        const res = await api.Get('admins/document-ai', {});
        if (res?.status === 200) {
            const data = res.data.data;
            setInfo(data);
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
                    ? 'adminDocumentAi.enableConfirm'
                    : 'adminDocumentAi.disableConfirm'
            ),
            onClick: async () => {
                const res = await api.Put('admins/document-ai', { enabled: enabled === 'true' });
                showSnackbar(
                    t(res?.status === 200 ? 'adminSetting.save.success' : 'adminSetting.save.fail'),
                    res?.status === 200 ? 'success' : 'error'
                );
                await load();
            },
        });

    const backfill = () =>
        openDialog('alert', {
            title: t('adminDocumentAi.backfill'),
            description: t('adminDocumentAi.backfillConfirm'),
            onClick: async () => {
                const res = await api.Post('admins/document-ai/backfill', null);
                showSnackbar(
                    t(
                        res?.code === 200
                            ? 'adminDocumentAi.backfillStarted'
                            : 'adminSetting.save.fail'
                    ),
                    res?.code === 200 ? 'success' : 'error'
                );
            },
        });

    const available = info?.available === true;
    const card = {
        border: `1px solid ${palette.control_border_normal}`,
        borderRadius: 2,
        p: 6,
        background: palette.bg_white,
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

            {info && !available && (
                <Typography variant="body7" color="text_60" sx={{ pl: { md: 2 } }}>
                    {t('adminDocumentAi.unavailable')}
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
                <FormControl disabled={!available} sx={available ? undefined : { opacity: 0.6 }}>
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
                        disabled={!available}
                        onClick={save}
                        sx={{ px: { xs: '29.5px', md: 2 }, minWidth: 80 }}
                    >
                        <Typography variant={'body9'} color={'white'}>
                            {t('common.button.save')}
                        </Typography>
                    </StyledButton>
                </Stack>
            </Box>

            {available && info?.enabled && (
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
