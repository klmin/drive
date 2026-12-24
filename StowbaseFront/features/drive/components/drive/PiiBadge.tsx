import { Typography } from '@mui/material';
import { useTranslations } from 'use-intl';
import palette from '@/shared/theme/palette';
import { BaseTooltip } from '@/shared/components/tooltip/BaseTooltip';

/** 목록 이름 옆 — 지금 내용에서 고위험 민감정보가 발견된 파일. 회사 밖 공유는 서버가 묻거나 막는다 */
export default function PiiBadge() {
    const t = useTranslations();
    return (
        <BaseTooltip title={t('pii.badgeTooltip')}>
            <Typography
                variant="body9"
                component="span"
                sx={{
                    flexShrink: 0,
                    px: 1,
                    borderRadius: 1,
                    color: palette.status_warning,
                    backgroundColor: palette.status_warning_bg,
                    whiteSpace: 'nowrap',
                }}
            >
                {t('pii.badge')}
            </Typography>
        </BaseTooltip>
    );
}
