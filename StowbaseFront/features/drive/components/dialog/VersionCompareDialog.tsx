import {
    Box,
    CircularProgress,
    Dialog,
    DialogContent,
    DialogTitle,
    MenuItem,
    Stack,
    TextField,
    Typography,
} from '@mui/material';
import { useEffect, useState } from 'react';
import { useTranslations } from 'use-intl';
import VersionChangeSummary from '@/features/drive/components/dialog/VersionChangeSummary';
import Image from '@/shared/components/Image';
import useClientConfig from '@/shared/hooks/useClientConfig';
import palette from '@/shared/theme/palette';
import { errorCodeOf, isApiError } from '@/shared/utils/apiResponse';
import { compareVersions } from '@/features/drive/apis/versionApi';
import type { Version } from '@/features/drive/apis/versionApi';
import { malwareErrorMessage } from '@/features/drive/utils/malware';
import { inOrder } from '@/features/drive/utils/versionCompare';
import type { Schemas } from '@/types/api';

type Comparison = Schemas['VersionCompareResponse'];
type Segment = Schemas['VersionTextSegment'];

const UNAVAILABLE_MESSAGE = {
    UNSUPPORTED: 'versionCompare.unsupported',
    TOO_LARGE: 'versionCompare.tooLarge',
    NO_TEXT: 'versionCompare.noText',
    EXTRACTION_FAILED: 'versionCompare.extractionFailed',
} as const;

const SEGMENT_STYLE = {
    DELETED: { background: palette.status_error_bg, textDecoration: 'line-through' },
    INSERTED: { background: palette.tone_green_bg, textDecoration: 'none' },
} as const;

type State =
    | { phase: 'loading' }
    | { phase: 'done'; data: Comparison }
    | { phase: 'error'; message: string };

type VersionCompareDialogProps = {
    open: boolean;
    onClose: () => void;
    /** 버전 기록 전체(현재 버전 포함) */
    versions: Version[];
    from: Version;
    to: Version;
    ss?: number;
};

const Text = ({ segment }: { segment: Segment }) => {
    if (segment.type === 'EQUAL') return <>{segment.text}</>;
    const Tag = segment.type === 'DELETED' ? 'del' : 'ins';
    return <Tag style={SEGMENT_STYLE[segment.type]}>{segment.text}</Tag>;
};

/** 두 버전의 글자 비교 — 더해진 글은 초록, 지워진 글은 빨강 취소선 */
export default function VersionCompareDialog({
    open,
    onClose,
    versions,
    from,
    to,
    ss,
}: VersionCompareDialogProps) {
    const t = useTranslations();
    const { documentAiEnabled } = useClientConfig();
    const [[before, after], setPair] = useState(() => inOrder(from, to));
    const [state, setState] = useState<State>({ phase: 'loading' });

    useEffect(() => {
        const request = new AbortController();
        setState({ phase: 'loading' });
        compareVersions(before, after, ss, request.signal).then(res => {
            if (request.signal.aborted) return;
            if (!isApiError(res) && res?.data) {
                setState({ phase: 'done', data: res.data });
                return;
            }
            const busy = isApiError(res) && res.code === 429;
            setState({
                phase: 'error',
                message:
                    malwareErrorMessage(errorCodeOf(res), t) ??
                    t(busy ? 'versionCompare.busy' : 'versionCompare.failed'),
            });
        });
        return () => request.abort();
    }, [before, after, ss, t]);

    const label = (v: Version) =>
        `${t('resourceVersionDialog.version')} ${v.versionNumber}` +
        (v.versionType === 'CURRENT' ? ` (${t('versionCompare.current')})` : '');

    const picker = (selected: Version, other: Version, name: string) => (
        <TextField
            select
            fullWidth
            size="small"
            label={name}
            value={versions.indexOf(selected)}
            disabled={state.phase === 'loading'}
            onChange={e => setPair(inOrder(versions[Number(e.target.value)], other))}
        >
            {versions.map((v, index) => (
                <MenuItem key={index} value={index} disabled={v === other}>
                    {label(v)}
                </MenuItem>
            ))}
        </TextField>
    );

    const notice = (text: string) => (
        <Typography variant="body7" color="text_60" textAlign="center" py={8}>
            {text}
        </Typography>
    );

    const result = (data: Comparison) => {
        // 창을 연 뒤 새 버전이 저장되면 화면이 아는 번호와 다른 버전을 비교한 것이다
        if (data.fromVersion !== before.versionNumber || data.toVersion !== after.versionNumber)
            return notice(t('versionCompare.outdated'));
        if (data.status !== 'COMPARED') return notice(t(UNAVAILABLE_MESSAGE[data.status]));
        if (data.changes.length === 0) return notice(t('versionCompare.same'));
        return (
            <Stack gap={1.5}>
                {documentAiEnabled && (
                    <VersionChangeSummary before={before} after={after} ss={ss} />
                )}
                {data.changes.map((change, index) => (
                    <Box
                        key={index}
                        sx={{
                            p: 2,
                            border: `1px solid ${palette.btn_border}`,
                            borderRadius: 1,
                            whiteSpace: 'pre-wrap',
                            wordBreak: 'break-word',
                        }}
                    >
                        <Typography variant="body8" color="text_80" component="div">
                            {change.segments.map((segment, i) => (
                                <Text key={i} segment={segment} />
                            ))}
                        </Typography>
                    </Box>
                ))}
                {data.more && (
                    <Typography variant="body9" color="text_60">
                        {t('versionCompare.more')}
                    </Typography>
                )}
                <Typography variant="body9" color="text_60">
                    {t('versionCompare.notice')}
                </Typography>
            </Stack>
        );
    };

    return (
        <Dialog
            open={open}
            onClose={onClose}
            fullWidth
            maxWidth="md"
            PaperProps={{ sx: { borderRadius: 4, p: { xs: 3, md: 6 } } }}
        >
            <DialogTitle sx={{ p: 0 }}>
                <Stack direction="row" justifyContent="space-between" py={2}>
                    <Typography variant="body1" color="text_100">
                        {t('versionCompare.title')}
                    </Typography>
                    <Image
                        src="/common/icon-ic-close.svg"
                        width={24}
                        height={24}
                        alt="close"
                        onClick={onClose}
                        style={{ cursor: 'pointer' }}
                    />
                </Stack>
                <Stack direction="row" gap={2} mt={2}>
                    {picker(before, after, t('versionCompare.before'))}
                    {picker(after, before, t('versionCompare.after'))}
                </Stack>
            </DialogTitle>
            <DialogContent sx={{ p: 0, mt: 3, minHeight: 200 }}>
                {state.phase === 'loading' && (
                    <Stack alignItems="center" gap={2} py={8}>
                        <CircularProgress size={24} />
                        <Typography variant="body7" color="text_60">
                            {t('versionCompare.loading')}
                        </Typography>
                    </Stack>
                )}
                {state.phase === 'error' && notice(state.message)}
                {state.phase === 'done' && result(state.data)}
            </DialogContent>
        </Dialog>
    );
}
