import {
    Box,
    IconButton,
    List,
    ListItemButton,
    ListItemText,
    Stack,
    Typography,
} from '@mui/material';
import CloseIcon from '@mui/icons-material/Close';
import { useTranslations } from 'use-intl';
import dayjs from 'dayjs';
import palette from '@/shared/theme/palette';
import StyledButton from '@/shared/components/button/StyledButton';
import type { Schemas } from '@/types/api';

type ConversationListProps = {
    conversations: Schemas['AssistantConversationSummaryResponse'][];
    selectedSeq: number | null | undefined;
    hasNext: boolean;
    onSelect: (conversationSeq: number | null) => void;
    onNew: () => void;
    onDelete: (conversationSeq: number | null) => void;
    onMore: () => void;
};

/** 내 대화 목록(최근 순) — 누르면 열고, X 로 지운다 */
export default function ConversationList({
    conversations,
    selectedSeq,
    hasNext,
    onSelect,
    onNew,
    onDelete,
    onMore,
}: ConversationListProps) {
    const t = useTranslations();
    return (
        <Stack sx={{ height: '100%', minHeight: 0 }} gap={1}>
            <StyledButton color={'btn_point_bg'} variant="contained" size="mdall" onClick={onNew}>
                <Typography variant={'body5'} color={'white'} noWrap>
                    {t('assistant.newConversation')}
                </Typography>
            </StyledButton>
            <Box sx={{ flex: 1, minHeight: 0, overflowY: 'auto' }}>
                {conversations.length === 0 ? (
                    <Typography variant="body9" color="text_60" component="p" sx={{ p: 1 }}>
                        {t('assistant.noConversations')}
                    </Typography>
                ) : (
                    <List dense disablePadding>
                        {conversations.map(c => (
                            <ListItemButton
                                key={c.conversationSeq}
                                selected={c.conversationSeq === selectedSeq}
                                onClick={() => onSelect(c.conversationSeq)}
                                sx={{
                                    borderRadius: 1,
                                    pr: 0.5,
                                    '&.Mui-selected': { bgcolor: palette.menu_item_selected_bg },
                                    '& .delete': { visibility: 'hidden' },
                                    '&:hover .delete, &.Mui-selected .delete': {
                                        visibility: 'visible',
                                    },
                                }}
                            >
                                <ListItemText
                                    primary={`${c.scoped ? '📁 ' : ''}${c.title}`}
                                    secondary={dayjs(c.updatedDate).format('YYYY-MM-DD HH:mm')}
                                    primaryTypographyProps={{ noWrap: true, variant: 'body8' }}
                                    secondaryTypographyProps={{ variant: 'body9' }}
                                />
                                <IconButton
                                    className="delete"
                                    size="small"
                                    aria-label={t('assistant.delete')}
                                    onClick={e => {
                                        e.stopPropagation();
                                        onDelete(c.conversationSeq);
                                    }}
                                >
                                    <CloseIcon fontSize="inherit" />
                                </IconButton>
                            </ListItemButton>
                        ))}
                    </List>
                )}
                {hasNext && (
                    <Box sx={{ textAlign: 'center', py: 1 }}>
                        <StyledButton variant="outlined" size="mdall" onClick={onMore}>
                            <Typography variant="body7">{t('assistant.more')}</Typography>
                        </StyledButton>
                    </Box>
                )}
            </Box>
        </Stack>
    );
}
