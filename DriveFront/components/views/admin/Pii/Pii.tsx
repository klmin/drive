import { Stack, Table, TableBody, TableCell, TableHead, TableRow, Typography } from '@mui/material';
import Box from '@mui/material/Box';
import dayjs from 'dayjs';
import { useCallback, useEffect, useState } from 'react';
import { useTranslations } from 'next-intl';
import palette from '@/theme/palette';
import api from '@/utils/api';
import { body, isApiError } from '@/utils/apiResponse';
import type { Schemas } from '@/types/api';
import StyledButton from '@/components/common/button/StyledButton';
import { CardTitle, Choice, OnOff, card } from '@/components/views/admin/common/SettingControls';
import { useDialog } from '@/provider/DialogProvider';
import { useSnackbarContext } from '@/provider/SnackbarProvider';
import { piiCountsText, piiFindingNote } from '@/utils/pii';

/** 등급별 파일 수 표시 순서 — 백엔드 PiiLevel + 결과 없음 */
const LEVELS = ['HIGH', 'LOW', 'NONE', 'UNSCANNED'];
/** 백엔드 PiiSharePolicy */
const SHARE_POLICIES = ['OFF', 'WARN', 'BLOCK'];
const PAGE_SIZE = 20;

/**
 * 관리자 "민감정보 탐지" — 테넌트 설정(탐지 기본 꺼짐·외부 공유 정책 기본 WARN), 등급별 파일 수, 기존 파일 검사(백필), 고위험 파일 목록.
 * 서버에서 꺼져 있으면(available=false) 안내만 보이고 설정은 막는다.
 */
type PiiProps = {
    loading: boolean;
    setLoading: (loading: boolean) => void;
};

/** 목록 다음 쪽 커서 — 서버가 준 nextCursorValue·nextCursor 그대로 */
type Cursor = { value: unknown; id: number | undefined };

export default function Pii({ loading, setLoading }: PiiProps) {
    const t = useTranslations();
    const { openDialog } = useDialog();
    const { showSnackbar } = useSnackbarContext();
    const [info, setInfo] = useState<Schemas['PiiStatusResponse'] | null>(null);
    const [scanEnabled, setScanEnabled] = useState('false');
    const [sharePolicy, setSharePolicy] = useState('WARN');
    const [highFiles, setHighFiles] = useState<Schemas['PiiHighFileResponse'][]>([]);
    const [cursor, setCursor] = useState<Cursor | null>(null);

    const loadHighFiles = useCallback(async (after: Cursor | null) => {
        const res = await api.Get<Schemas['ApiResponseListPiiHighFileResponse']>(
            'admins/pii/high-files',
            {
                params: { ps: PAGE_SIZE, cv: after?.value, ci: after?.id },
            }
        );
        if (isApiError(res) || res?.status !== 200) return;
        const page = res.data;
        const files = page.data ?? [];
        setHighFiles(prev => (after ? [...prev, ...files] : files));
        setCursor(page.hasNext ? { value: page.nextCursorValue, id: page.nextCursor } : null);
    }, []);

    const load = useCallback(async () => {
        const res = await api.Get<Schemas['ApiResponsePiiStatusResponse']>('admins/pii', {});
        if (!isApiError(res) && res?.status === 200) {
            const data = res.data.data ?? null;
            setInfo(data);
            setScanEnabled(String(data?.scanEnabled === true));
            setSharePolicy(data?.sharePolicy ?? 'WARN');
            setLoading(!loading);
            if (data?.available) await loadHighFiles(null);
        }
        // eslint-disable-next-line react-hooks/exhaustive-deps
    }, []);

    useEffect(() => {
        load();
    }, [load]);

    const save = () =>
        openDialog('alert', {
            title: t('adminPii.saveConfirmTitle'),
            description: t(
                scanEnabled === 'true' ? 'adminPii.saveConfirm' : 'adminPii.disableConfirm'
            ),
            onClick: async () => {
                const res = await api.Put<Schemas['ApiResponseVoid']>('admins/pii', {
                    scanEnabled: scanEnabled === 'true',
                    sharePolicy,
                });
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
            title: t('adminPii.backfill'),
            description: t('adminPii.backfillConfirm'),
            onClick: async () => {
                const res = body(
                    await api.Post<Schemas['ApiResponseVoid']>('admins/pii/backfill', null)
                );
                const started = !isApiError(res) && res?.code === 200;
                showSnackbar(
                    t(started ? 'adminPii.backfillStarted' : 'adminSetting.save.fail'),
                    started ? 'success' : 'error'
                );
            },
        });

    const available = info?.available === true;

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
                {t('adminPii.description')}
            </Typography>

            {info && !available && (
                <Typography variant="body7" color="text_60" sx={{ pl: { md: 2 } }}>
                    {t('adminPii.unavailable')}
                </Typography>
            )}

            <Box sx={card}>
                <CardTitle title={t('adminPii.scan')} description={t('adminPii.scanDesc')} />
                <OnOff
                    name="pii-scan"
                    value={scanEnabled}
                    onChange={setScanEnabled}
                    disabled={!available}
                />
                <Box sx={{ mt: 4 }}>
                    <CardTitle
                        title={t('adminPii.sharePolicy')}
                        description={t('adminPii.sharePolicyDesc')}
                    />
                    <Choice
                        name="pii-share-policy"
                        value={sharePolicy}
                        onChange={setSharePolicy}
                        disabled={!available || scanEnabled !== 'true'}
                        options={SHARE_POLICIES.map(policy => ({
                            value: policy,
                            label: t(`adminPii.policy.${policy}`),
                        }))}
                    />
                </Box>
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

            {available && (
                <Box sx={card}>
                    <CardTitle
                        title={t('adminPii.files')}
                        description={t('adminPii.filesDesc', {
                            threshold: info?.lowThreshold ?? 0,
                        })}
                    />
                    <Stack direction="row" flexWrap="wrap" gap={4} sx={{ py: 2 }}>
                        {LEVELS.map(level => (
                            <Stack key={level} sx={{ minWidth: 96 }}>
                                <Typography variant="body9" color="text_60">
                                    {t(`adminPii.level.${level}`)}
                                </Typography>
                                <Typography
                                    variant="body3"
                                    sx={{
                                        color:
                                            level === 'HIGH' && info?.files?.[level]
                                                ? palette.status_error
                                                : palette.text_80,
                                    }}
                                >
                                    {(info?.files?.[level] ?? 0).toLocaleString()}
                                </Typography>
                            </Stack>
                        ))}
                    </Stack>
                    {info?.scanEnabled && (
                        <Stack alignItems={'flex-end'}>
                            <StyledButton
                                color={'btn_point_bg'}
                                variant="contained"
                                onClick={backfill}
                                sx={{ px: 2, minWidth: 80 }}
                            >
                                <Typography variant={'body9'} color={'white'}>
                                    {t('adminPii.backfill')}
                                </Typography>
                            </StyledButton>
                        </Stack>
                    )}
                </Box>
            )}

            {available && (
                <Box sx={card}>
                    <CardTitle title={t('adminPii.high')} description={t('adminPii.highDesc')} />
                    {highFiles.length === 0 ? (
                        <Typography variant="body7" color="text_60" sx={{ py: 2 }}>
                            {t('adminPii.highEmpty')}
                        </Typography>
                    ) : (
                        <Table size="small">
                            <TableHead>
                                <TableRow>
                                    {['fileName', 'owner', 'found', 'scannedAt'].map(column => (
                                        <TableCell key={column}>
                                            <Typography variant="body9" color="text_60">
                                                {t(`adminPii.column.${column}`)}
                                            </Typography>
                                        </TableCell>
                                    ))}
                                </TableRow>
                            </TableHead>
                            <TableBody>
                                {highFiles.map(file => (
                                    <TableRow key={`${file.userSeq}-${file.resourceSeq}`}>
                                        <TableCell>
                                            <Typography variant="body7" color="text_80">
                                                {file.fileName}
                                            </Typography>
                                            <Typography variant="body9" color="text_60">
                                                {file.folderPath ?? '/'}
                                            </Typography>
                                        </TableCell>
                                        <TableCell>
                                            <Typography variant="body7" color="text_80">
                                                {file.userName}
                                            </Typography>
                                            <Typography variant="body9" color="text_60">
                                                {file.userId}
                                            </Typography>
                                        </TableCell>
                                        <TableCell>
                                            <Typography variant="body7" color="text_80">
                                                {piiCountsText(file.counts, t)}
                                            </Typography>
                                            <Typography variant="body9" color="text_60">
                                                {piiFindingNote(
                                                    // 고위험 목록이라 등급은 HIGH — 부가 설명은 firstPage·truncated 만 본다
                                                    {
                                                        level: 'HIGH',
                                                        counts: file.counts,
                                                        firstPage: file.firstPage,
                                                        truncated: file.truncated,
                                                    },
                                                    t
                                                )}
                                            </Typography>
                                        </TableCell>
                                        <TableCell>
                                            <Typography variant="body7" color="text_80" noWrap>
                                                {dayjs(file.scannedAt).format('YYYY. M. D. H:mm')}
                                            </Typography>
                                        </TableCell>
                                    </TableRow>
                                ))}
                            </TableBody>
                        </Table>
                    )}
                    {cursor && (
                        <Stack alignItems={'center'} sx={{ pt: 3 }}>
                            <StyledButton
                                variant="outlined"
                                onClick={() => loadHighFiles(cursor)}
                                sx={{ px: 2 }}
                            >
                                <Typography variant={'body9'} color={'text_80'}>
                                    {t('adminPii.more')}
                                </Typography>
                            </StyledButton>
                        </Stack>
                    )}
                </Box>
            )}
        </Box>
    );
}
