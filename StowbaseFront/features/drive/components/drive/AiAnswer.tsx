import { Box, Stack, Typography } from '@mui/material';
import { useTranslations } from 'use-intl';
import palette from '@/shared/theme/palette';
import StyledButton from '@/shared/components/button/StyledButton';
import { useRouter } from '@/shared/hooks/useRouter';
import { ROUTES } from '@/shared/constants/routes';

/**
 * 검색 결과 위 "AI 에게 묻기" — 검색어를 들고 AI 어시스턴트로 가서 바로 묻는다(이어 묻기·범위 지정은 거기서).
 * 근거 본문이 외부 AI 로 나가므로 사용자가 눌렀을 때만 묻는다.
 */
type AiAnswerProps = {
    /** 검색어 */
    question: string;
};

export default function AiAnswer({ question }: AiAnswerProps) {
    const t = useTranslations();
    const router = useRouter();

    return (
        <Box sx={{ mb: 3, p: 2, border: `1px solid ${palette.btn_border}`, borderRadius: 1 }}>
            <Stack direction="row" alignItems="center" justifyContent="space-between" gap={2}>
                <Stack minWidth={0}>
                    <Typography variant="body6" color="text_80" noWrap>
                        {t('aiAnswer.title', { question })}
                    </Typography>
                    <Typography variant="body9" color="text_60">
                        {t('aiAnswer.notice')}
                    </Typography>
                </Stack>
                <StyledButton
                    color={'btn_point_bg'}
                    variant="contained"
                    size="mdall"
                    onClick={() =>
                        router.push({ pathname: ROUTES.ASSISTANT, query: { q: question } })
                    }
                >
                    <Typography variant={'body5'} color={'white'} noWrap>
                        {t('aiAnswer.ask')}
                    </Typography>
                </StyledButton>
            </Stack>
        </Box>
    );
}
