'use client';

import { useCallback, useEffect, useRef, useState } from 'react';
import Head from 'next/head';
import { Box, Chip, CircularProgress, Stack, TextField, Typography } from '@mui/material';
import { useTranslations } from 'next-intl';
import palette from '@/theme/palette';
import { ROUTES } from '@/constants/routes';
import { useRouter } from '@/hooks/useRouter';
import useClientConfig from '@/hooks/useClientConfig';
import useBrandingConfig from '@/hooks/useBrandingConfig';
import useDevice from '@/hooks/useDevice';
import { useVvh } from '@/hooks/useVvh';
import { useDialog } from '@/provider/DialogProvider';
import { useSnackbarContext } from '@/provider/SnackbarProvider';
import { useDrivePreview } from '@/hooks/useDrivePreview';
import { getResourceDetail } from '@/apis/resourceApi';
import {
    askInConversation,
    deleteConversation,
    getConversation,
    listConversations,
    startConversation,
} from '@/apis/assistantApi';
import { parseScopeParam } from '@/utils/assistantScope';
import { toCriteriaRequest } from '@/utils/assistantCriteria';
import StyledButton from '@/components/common/button/StyledButton';
import ConversationList from '@/components/views/assistant/ConversationList';
import AssistantTurn from '@/components/views/assistant/AssistantTurn';
import ScopeChips from '@/components/views/assistant/ScopeChips';

/**
 * AI 어시스턴트 — 범위를 정해 묻고 이어 묻는다(docs/design/ai-assistant.md §5).
 * 찾기가 켜져 있으면 "지난주 엑셀" 같은 요청은 파일 목록으로 답하고, 조건 칩을 고쳐 다시 찾는다(ai-assistant-nl-search.md).
 * 쿼리: c=대화 seq(열기) · scope=ss:seq,…(새 대화 범위, 우클릭 "AI 에게 묻기") · q=질문(바로 묻기, 검색 화면에서)
 * 대화가 시작되면 범위는 고정 — 바꾸려면 새 대화.
 */
export default function Assistant() {
    const t = useTranslations();
    const router = useRouter();
    const { documentAiEnabled, assistantSearchEnabled } = useClientConfig();
    const { tabTitle, serviceName } = useBrandingConfig();
    const { isTabletOrMobile } = useDevice();
    const { openDialog } = useDialog();
    const { showSnackbar } = useSnackbarContext();
    const { handlePreview } = useDrivePreview({ t });
    useVvh();

    const [conversations, setConversations] = useState([]);
    const [page, setPage] = useState({ hasNext: false });
    // 열린 대화 { conversation, turns } — null 이면 새 대화(draftScope 로 시작)
    const [opened, setOpened] = useState(null);
    const [draftScope, setDraftScope] = useState([]);
    const [question, setQuestion] = useState('');
    // 답을 기다리는 질문 — 화면에 먼저 보여 주고 입력을 막는다
    const [pending, setPending] = useState(null);
    const [showList, setShowList] = useState(false);
    const threadEnd = useRef(null);
    const handledQuery = useRef(null);

    const loadList = useCallback(async (cursor = null) => {
        const body = await listConversations(cursor);
        if (body?.code !== 200) return;
        setConversations(prev => (cursor ? [...prev, ...body.data] : body.data));
        setPage({
            hasNext: body.hasNext === true,
            nextCursor: body.nextCursor,
            nextCursorValue: body.nextCursorValue,
        });
    }, []);

    const open = useCallback(
        async conversationSeq => {
            const body = await getConversation(conversationSeq);
            if (body?.code !== 200) {
                showSnackbar(body?.message || t('assistant.loadFailed'), 'error');
                return;
            }
            setOpened(body.data);
            setShowList(false);
        },
        [showSnackbar, t]
    );

    const ask = useCallback(
        // conversation: 이어 물을 대화(null 이면 scope 로 새 대화) — 쿼리 진입은 이전 대화에 붙지 않게 null 을 넘긴다
        // criteria: 칩을 고친 조건 — 질문 대신 보내 LLM 없이 다시 찾는다(입력창은 건드리지 않는다)
        async (text, scope, conversation = opened, criteria = null) => {
            const q = text.trim();
            if ((!q && !criteria) || pending) return;
            setPending(q || t('assistant.criteriaChanged'));
            if (!criteria) setQuestion('');
            const body = conversation
                ? await askInConversation(
                      conversation.conversation.conversationSeq,
                      q || undefined,
                      criteria ? toCriteriaRequest(criteria) : undefined
                  )
                : await startConversation(
                      q,
                      scope.map(({ ss, resourceSeq }) => ({ ss, resourceSeq }))
                  );
            setPending(null);
            if (body?.code !== 200) {
                if (!criteria) setQuestion(q); // 다시 보낼 수 있게 돌려 둔다
                showSnackbar(body?.message || t('assistant.failed'), 'error');
                return;
            }
            if (conversation) {
                setOpened(prev => ({
                    conversation: {
                        ...prev.conversation,
                        turnCount: prev.conversation.turnCount + 1,
                    },
                    turns: [...prev.turns, body.data],
                }));
            } else {
                setOpened({ conversation: body.data.conversation, turns: [body.data.turn] });
                router.replace(
                    {
                        pathname: ROUTES.ASSISTANT,
                        query: { c: body.data.conversation.conversationSeq },
                    },
                    undefined,
                    {
                        shallow: true,
                    }
                );
            }
            loadList();
        },
        [opened, pending, router, showSnackbar, t, loadList]
    );

    // 찾기 턴의 칩 수정 — 찾기 턴은 열린 대화에만 있다
    const research = criteria => ask('', [], opened, criteria);

    const startNew = (scope = []) => {
        setOpened(null);
        setDraftScope(scope);
        setShowList(false);
        router.replace(ROUTES.ASSISTANT, undefined, { shallow: true });
    };

    const remove = conversationSeq =>
        openDialog('alert', {
            title: t('assistant.deleteTitle'),
            description: t('assistant.deleteDescription'),
            onClick: async () => {
                const body = await deleteConversation(conversationSeq);
                if (body?.code !== 200) {
                    showSnackbar(body?.message || t('assistant.failed'), 'error');
                    return;
                }
                setConversations(prev => prev.filter(c => c.conversationSeq !== conversationSeq));
                if (opened?.conversation.conversationSeq === conversationSeq) startNew();
            },
        });

    const openSource = async source => {
        const detail = await getResourceDetail(source.resourceSeq, { ss: source.ss });
        if (!detail) {
            showSnackbar(t('assistant.openFailed'), 'error');
            return;
        }
        handlePreview(detail);
    };

    useEffect(() => {
        if (documentAiEnabled) loadList();
    }, [documentAiEnabled, loadList]);

    // 쿼리로 들어온 진입(대화 열기 · 범위 · 바로 묻기)은 한 번만 처리한다
    useEffect(() => {
        if (!router.isReady || !documentAiEnabled) return;
        const key = JSON.stringify(router.query);
        if (handledQuery.current === key) return;
        handledQuery.current = key;
        const { c, scope, q } = router.query;
        if (c) {
            open(c);
            return;
        }
        (async () => {
            const keys = parseScopeParam(scope);
            const details = await Promise.all(
                keys.map(k => getResourceDetail(k.resourceSeq, { ss: k.ss }))
            );
            const items = keys
                .map(
                    (k, i) =>
                        details[i] && {
                            ...k,
                            name: details[i].resourceName,
                            folder: details[i].resourceType === 'FOLDER',
                        }
                )
                .filter(Boolean);
            setOpened(null);
            setDraftScope(items);
            if (q) ask(String(q), items, null);
        })();
        // ask·open 은 매 렌더 새로 만들어진다 — 쿼리가 바뀔 때만 처리
        // eslint-disable-next-line react-hooks/exhaustive-deps
    }, [router.isReady, router.query, documentAiEnabled]);

    useEffect(() => {
        threadEnd.current?.scrollIntoView({ behavior: 'smooth', block: 'end' });
    }, [opened?.turns?.length, pending]);

    const onKeyDown = e => {
        // 한글 조합 중 Enter 는 글자 확정이다
        if (e.key === 'Enter' && !e.shiftKey && !e.nativeEvent.isComposing) {
            e.preventDefault();
            ask(question, draftScope);
        }
    };

    if (documentAiEnabled === null) return null;

    const scope = opened ? opened.conversation.scope : draftScope;
    const turns = opened?.turns ?? [];
    const listVisible = !isTabletOrMobile || showList;

    return (
        <>
            <Head>
                <title>{t('meta.assistant', { tabTitle })}</title>
                <meta property="title" content={serviceName} />
            </Head>
            {/* 헤더 아래 남은 높이를 채운다 — 대화는 안에서 스크롤, 입력창은 아래에 고정 */}
            <Stack
                sx={{
                    height: {
                        xs: 'calc(var(--vvh, 1vh) * 100 - var(--app-banner-height, 0px) - 56px)',
                        md: 'calc(var(--vvh, 1vh) * 100 - var(--app-banner-height, 0px) - 64px)',
                    },
                    minHeight: 0,
                    p: isTabletOrMobile ? 2 : 3,
                    gap: 2,
                }}
            >
                <Stack direction="row" alignItems="center" justifyContent="space-between">
                    <Typography variant="h5" color="text_100">
                        {t('assistant.title')}
                    </Typography>
                    {isTabletOrMobile && documentAiEnabled && (
                        <StyledButton
                            variant="outlined"
                            size="mdall"
                            onClick={() => setShowList(v => !v)}
                        >
                            <Typography variant="body7">
                                {showList
                                    ? t('assistant.backToChat')
                                    : t('assistant.conversations')}
                            </Typography>
                        </StyledButton>
                    )}
                </Stack>

                {!documentAiEnabled ? (
                    <Typography variant="body7" color="text_60">
                        {t('assistant.unavailable')}
                    </Typography>
                ) : (
                    <Stack direction="row" sx={{ flex: 1, minHeight: 0, gap: 3 }}>
                        {listVisible && (
                            <Box
                                sx={{
                                    width: isTabletOrMobile ? '100%' : 260,
                                    flexShrink: 0,
                                    minHeight: 0,
                                }}
                            >
                                <ConversationList
                                    conversations={conversations}
                                    selectedSeq={opened?.conversation.conversationSeq}
                                    hasNext={page.hasNext}
                                    onSelect={seq =>
                                        router.replace({
                                            pathname: ROUTES.ASSISTANT,
                                            query: { c: seq },
                                        })
                                    }
                                    onNew={() => startNew()}
                                    onDelete={remove}
                                    onMore={() => loadList(page)}
                                />
                            </Box>
                        )}
                        {(!isTabletOrMobile || !showList) && (
                            <Stack sx={{ flex: 1, minWidth: 0, minHeight: 0, gap: 2 }}>
                                <Stack
                                    gap={2}
                                    sx={{ flex: 1, minHeight: 0, overflowY: 'auto', pr: 1 }}
                                >
                                    {turns.length === 0 && !pending && (
                                        <Stack
                                            gap={1}
                                            sx={{ m: 'auto', maxWidth: 480, textAlign: 'center' }}
                                        >
                                            <Typography variant="body6" color="text_80">
                                                {t(
                                                    assistantSearchEnabled
                                                        ? 'assistant.emptyTitleSearch'
                                                        : 'assistant.emptyTitle'
                                                )}
                                            </Typography>
                                            {assistantSearchEnabled && (
                                                <Stack
                                                    direction="row"
                                                    gap={0.75}
                                                    flexWrap="wrap"
                                                    justifyContent="center"
                                                >
                                                    {t.raw('assistant.examples').map(example => (
                                                        <Chip
                                                            key={example}
                                                            size="small"
                                                            variant="outlined"
                                                            label={example}
                                                            onClick={() => ask(example, draftScope)}
                                                        />
                                                    ))}
                                                </Stack>
                                            )}
                                            <Typography variant="body9" color="text_60">
                                                {t('assistant.notice')}
                                            </Typography>
                                        </Stack>
                                    )}
                                    {turns.map(turn => (
                                        <AssistantTurn
                                            key={turn.turnSeq}
                                            turn={turn}
                                            scoped={scope.length > 0}
                                            busy={!!pending}
                                            onOpenSource={openSource}
                                            onOpenFile={openSource}
                                            onCriteriaChange={research}
                                        />
                                    ))}
                                    {pending && (
                                        <Stack gap={1.5}>
                                            <Box
                                                sx={{
                                                    alignSelf: 'flex-end',
                                                    px: 2,
                                                    py: 1.5,
                                                    borderRadius: 2,
                                                    maxWidth: '85%',
                                                    bgcolor: palette.menu_item_selected_bg,
                                                    whiteSpace: 'pre-wrap',
                                                }}
                                            >
                                                <Typography variant="body8">{pending}</Typography>
                                            </Box>
                                            <Stack direction="row" alignItems="center" gap={1.5}>
                                                <CircularProgress size={18} />
                                                <Typography variant="body7" color="text_60">
                                                    {t('assistant.asking')}
                                                </Typography>
                                            </Stack>
                                        </Stack>
                                    )}
                                    <div ref={threadEnd} />
                                </Stack>

                                <Stack gap={1}>
                                    <ScopeChips
                                        scope={scope}
                                        onRemove={
                                            opened
                                                ? undefined
                                                : item =>
                                                      setDraftScope(prev =>
                                                          prev.filter(
                                                              s =>
                                                                  !(
                                                                      s.ss === item.ss &&
                                                                      s.resourceSeq ===
                                                                          item.resourceSeq
                                                                  )
                                                          )
                                                      )
                                        }
                                    />
                                    <Stack direction="row" gap={1} alignItems="flex-end">
                                        <TextField
                                            fullWidth
                                            multiline
                                            maxRows={6}
                                            size="small"
                                            value={question}
                                            disabled={!!pending}
                                            placeholder={t(
                                                opened
                                                    ? 'assistant.placeholderFollowUp'
                                                    : assistantSearchEnabled
                                                      ? 'assistant.placeholderSearch'
                                                      : 'assistant.placeholder'
                                            )}
                                            onChange={e => setQuestion(e.target.value)}
                                            onKeyDown={onKeyDown}
                                            inputProps={{
                                                maxLength: 1000,
                                                'aria-label': t('assistant.placeholder'),
                                            }}
                                        />
                                        <StyledButton
                                            color={'btn_point_bg'}
                                            variant="contained"
                                            size="mdall"
                                            disabled={!!pending || !question.trim()}
                                            onClick={() => ask(question, draftScope)}
                                            sx={{ flexShrink: 0, minWidth: 72, height: 40 }}
                                        >
                                            <Typography variant={'body5'} color={'white'} noWrap>
                                                {t('assistant.send')}
                                            </Typography>
                                        </StyledButton>
                                    </Stack>
                                    <Typography variant="body9" color="text_40">
                                        {t('assistant.disclaimer')}
                                    </Typography>
                                </Stack>
                            </Stack>
                        )}
                    </Stack>
                )}
            </Stack>
        </>
    );
}
