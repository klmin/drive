import { Chip, Stack, Typography } from '@mui/material';
import { useTranslations } from 'use-intl';
import type { ScopeKey } from '@/shared/utils/assistantScope';

/** 범위 칩 한 칸 — 대화의 범위(서버) 또는 새 대화에서 고른 항목(available 없음) */
export type ScopeChipItem = ScopeKey & {
    name?: string | null;
    folder: boolean;
    available?: boolean;
};

type ScopeChipsProps = {
    scope: ScopeChipItem[];
    onRemove?: (item: ScopeChipItem) => void;
};

/**
 * 질문 범위 칩 — 새 대화에서만 지울 수 있다(대화가 시작되면 범위는 고정). 비면 '볼 수 있는 모든 문서'.
 * 지금 볼 수 없게 된 범위(available=false)는 취소선으로.
 */
export default function ScopeChips({ scope, onRemove }: ScopeChipsProps) {
    const t = useTranslations();
    return (
        <Stack direction="row" alignItems="center" gap={0.75} flexWrap="wrap">
            <Typography variant="body9" color="text_60">
                {t('assistant.scope')}
            </Typography>
            {scope.length === 0 ? (
                <Chip size="small" label={t('assistant.scopeAll')} />
            ) : (
                scope.map(item => (
                    <Chip
                        key={`${item.ss}:${item.resourceSeq}`}
                        size="small"
                        label={`${item.folder ? '📁' : '📄'} ${item.name ?? item.resourceSeq}`}
                        onDelete={onRemove ? () => onRemove(item) : undefined}
                        sx={
                            item.available === false
                                ? { textDecoration: 'line-through', opacity: 0.6 }
                                : undefined
                        }
                    />
                ))
            )}
        </Stack>
    );
}
