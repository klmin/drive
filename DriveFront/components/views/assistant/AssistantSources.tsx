import { Link, Stack, Typography } from '@mui/material';
import { useTranslations } from 'next-intl';
import type { Schemas } from '@/types/api';

export type AssistantSource = Schemas['AssistantTurnSource'];

type AssistantSourcesProps = {
    sources: AssistantSource[] | null | undefined;
    onOpen: (source: AssistantSource) => void;
};

/**
 * 답변 출처 — 번호는 답변 본문의 [n] 과 같다. 지금 볼 수 없는 파일(available=false)은 이름·앞부분 없이 회색으로.
 * 번호는 직접 그린다 — 목록 마커는 좁은 패딩에서 잘린다.
 */
export default function AssistantSources({ sources, onOpen }: AssistantSourcesProps) {
    const t = useTranslations();
    if (!sources?.length) return null;
    return (
        <Stack gap={0.75}>
            <Typography variant="body9" color="text_60">
                {t('assistant.sources')}
            </Typography>
            <Stack component="ol" gap={0.5} sx={{ m: 0, p: 0, listStyle: 'none' }}>
                {sources.map(source => (
                    <li key={source.no}>
                        {source.available ? (
                            <>
                                <Link
                                    component="button"
                                    type="button"
                                    underline="hover"
                                    onClick={() => onOpen(source)}
                                    sx={{ textAlign: 'left' }}
                                >
                                    <Typography variant="body8" color="text_80" component="span">
                                        {`[${source.no}] ${source.name}`}
                                        {source.pageNo != null &&
                                            ` · ${t('assistant.page', { page: source.pageNo })}`}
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
                            </>
                        ) : (
                            <Typography variant="body8" color="text_40" component="span">
                                {`[${source.no}] ${t('assistant.sourceUnavailable')}`}
                            </Typography>
                        )}
                    </li>
                ))}
            </Stack>
        </Stack>
    );
}
