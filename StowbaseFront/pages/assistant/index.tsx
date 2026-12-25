import { useCallback, useEffect, useRef, useState } from 'react';
import type { KeyboardEvent } from 'react';
import PageHead from '@/shared/components/PageHead';
import { Box, Chip, CircularProgress, Stack, TextField, Typography } from '@mui/material';
import { useTranslations } from 'use-intl';
import palette from '@/shared/theme/palette';
import { ROUTES } from '@/shared/constants/routes';
import { useRouter } from '@/shared/hooks/useRouter';
import useClientConfig from '@/shared/hooks/useClientConfig';
import useDevice from '@/shared/hooks/useDevice';
import { useVvh } from '@/shared/hooks/useVvh';
import { useDialog } from '@/shared/provider/DialogProvider';
import { useSnackbarContext } from '@/shared/provider/SnackbarProvider';
import { useDrivePreview } from '@/features/drive/hooks/useDrivePreview';
import { getResourceDetail } from '@/features/drive/apis/resourceApi';
import {
    askInConversation,
    deleteConversation,
    getConversation,
    listConversations,
    startConversation,
} from '@/features/assistant/apis/assistantApi';
import { parseScopeParam } from '@/shared/utils/assistantScope';
import { toCriteriaRequest } from '@/features/assistant/utils/assistantCriteria';
import type { AssistantCriteria } from '@/features/assistant/utils/assistantCriteria';
import type { ConversationCursor } from '@/features/assistant/apis/assistantApi';
import { errorCodeOf, isApiError } from '@/shared/utils/apiResponse';
import { ANSWER_INTERRUPTED } from '@/features/assistant/utils/answerStream';
import type { Schemas } from '@/types/api';
import StyledButton from '@/shared/components/button/StyledButton';
import ConversationList from '@/features/assistant/components/ConversationList';
import AssistantTurn, { AnswerBubble } from '@/features/assistant/components/AssistantTurn';
import ScopeChips from '@/features/assistant/components/ScopeChips';
import type { ScopeChipItem } from '@/features/assistant/components/ScopeChips';
import type { AssistantTurnItem } from '@/features/assistant/components/AssistantTurn';

/** 열린 대화 — 대화 정보와 지금까지의 턴 */
type OpenedConversation = {
    conversation: Schemas['AssistantConversationResponse'];
    turns: AssistantTurnItem[];
};

type ListPage = ConversationCursor & { hasNext: boolean };

/** 출처·찾은 파일을 열 때 필요한 키 */
type ResourceRef = { resourceSeq: number; ss: number };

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
    const { isTabletOrMobile } = useDevice();
    const { openDialog } = useDialog();
    const { showSnackbar } = useSnackbarContext();
    const { handlePreview } = useDrivePreview({ t });
    useVvh();

    const [conversations, setConversations] = useState<
        Schemas['AssistantConversationSummaryResponse'][]
    >([]);
    const [page, setPage] = useState<ListPage>({ hasNext: false });
    // 열린 대화 { conversation, turns } — null 이면 새 대화(draftScope 로 시작)
    const [opened, setOpened] = useState<OpenedConversation | null>(null);
    const [draftScope, setDraftScope] = useState<ScopeChipItem[]>([]);
    const [question, setQuestion] = useState('');
    // 답을 기다리는 질문 — 화면에 먼저 보여 주고 입력을 막는다
    const [pending, setPending] = useState<string | null>(null);
    // 만들어지는 중인 답변 — 다 되면 서버가 준 턴으로 바뀐다
    const [answering, setAnswering] = useState('');
    const [showList, setShowList] = useState(false);
    const threadEnd = useRef<HTMLDivElement>(null);
    const thread = useRef<HTMLDivElement>(null);
    const handledQuery = useRef<string | null>(null);
    // 지금 보고 있는 대화 — 답을 기다리는 동안 다른 대화로 옮기면 바뀐다. 늦게 온 답이 옮겨 간 화면에 섞이지 않게 견준다
    const view = useRef({ busy: false });

    /** 다른 대화로 옮긴다 — 만들던 답은 서버가 끝까지 만들어 저장하므로 화면에서만 지운다 */
    const enterView = useCallback(() => {
        view.current = { busy: false };
        setPending(null);
        setAnswering('');
        return view.current;
    }, []);

    const loadList = useCallback(async (cursor: ConversationCursor | null = null) => {
        const body = await listConversations(cursor);
        if (isApiError(body) || body?.code !== 200) return;
        const data = body.data ?? [];
        setConversations(prev => (cursor ? [...prev, ...data] : data));
        setPage({
            hasNext: body.hasNext === true,
            nextCursor: body.nextCursor,
            nextCursorValue: body.nextCursorValue,
        });
    }, []);

    const open = useCallback(
        async (conversationSeq: number) => {
            const entered = enterView();
            const body = await getConversation(conversationSeq);
            if (view.current !== entered) return;
            if (isApiError(body) || body?.code !== 200) {
                showSnackbar(body?.message || t('assistant.loadFailed'), 'error');
                return;
            }
            // 성공 봉투의 message 는 "OK" 라 data 가 빈 경우는 번역 문구로 알린다
            const conversation = body.data?.conversation;
            if (!conversation) {
                showSnackbar(t('assistant.loadFailed'), 'error');
                return;
            }
            setOpened({ conversation, turns: body.data?.turns ?? [] });
            setShowList(false);
        },
        [enterView, showSnackbar, t]
    );

    const ask = useCallback(
        // conversation: 이어 물을 대화(null 이면 scope 로 새 대화) — 쿼리 진입은 이전 대화에 붙지 않게 null 을 넘긴다
        // criteria: 칩을 고친 조건 — 질문 대신 보내 LLM 없이 다시 찾는다(입력창은 건드리지 않는다)
        async (
            text: string,
            scope: ScopeChipItem[],
            conversation: OpenedConversation | null = opened,
            criteria: AssistantCriteria | null = null
        ) => {
            const q = text.trim();
            const asked = view.current;
            if ((!q && !criteria) || asked.busy) return;
            asked.busy = true;
            setPending(q || t('assistant.criteriaChanged'));
            if (!criteria) setQuestion('');

            const here = () => view.current === asked;
            const onText = (piece: string) => {
                if (here()) setAnswering(prev => prev + piece);
            };
            const settle = () => {
                asked.busy = false;
                if (!here()) return;
                setPending(null);
                setAnswering('');
            };
            // 실패하면 다시 보낼 수 있게 질문을 돌려 둔다
            const fail = (body: unknown) => {
                loadList(); // 받다가 끊긴 답은 서버에 저장됐을 수 있다
                if (!here()) return;
                if (!criteria) setQuestion(q);
                const message =
                    errorCodeOf(body) === ANSWER_INTERRUPTED
                        ? t('assistant.interrupted')
                        : isApiError(body) && body.message;
                showSnackbar(message || t('assistant.failed'), 'error');
            };
            if (conversation) {
                const { conversationSeq } = conversation.conversation;
                const body = await askInConversation(
                    // TODO(ts): 열린 대화는 늘 seq 가 있다 — 서버 DTO 에 @NonNull 을 붙이면 Number() 를 뺀다
                    Number(conversationSeq),
                    q || undefined,
                    criteria ? toCriteriaRequest(criteria) : undefined,
                    onText
                );
                settle();
                const turn = isApiError(body) ? undefined : body?.data;
                if (!turn) {
                    fail(body);
                    return;
                }
                // 옮겼다가 돌아와 다시 읽은 대화에는 이 턴이 이미 있을 수 있다
                setOpened(prev =>
                    prev?.conversation.conversationSeq === conversationSeq &&
                    !prev.turns.some(({ turnSeq }) => turnSeq === turn.turnSeq)
                        ? {
                              conversation: {
                                  ...prev.conversation,
                                  turnCount: prev.conversation.turnCount + 1,
                              },
                              turns: [...prev.turns, turn],
                          }
                        : prev
                );
            } else {
                const body = await startConversation(
                    q,
                    scope.map(({ ss, resourceSeq }) => ({ ss, resourceSeq })),
                    onText
                );
                settle();
                const started = isApiError(body) ? undefined : body?.data;
                if (!started?.conversation) {
                    fail(body);
                    return;
                }
                if (here()) {
                    setOpened({
                        conversation: started.conversation,
                        turns: started.turn ? [started.turn] : [],
                    });
                    router.replace(
                        {
                            pathname: ROUTES.ASSISTANT,
                            query: { c: started.conversation.conversationSeq },
                        },
                        undefined,
                        { shallow: true }
                    );
                }
            }
            loadList();
        },
        [opened, router, showSnackbar, t, loadList]
    );

    // 찾기 턴의 칩 수정 — 찾기 턴은 열린 대화에만 있다
    const research = (criteria: AssistantCriteria) => ask('', [], opened, criteria);

    const startNew = (scope: ScopeChipItem[] = []) => {
        enterView();
        setOpened(null);
        setDraftScope(scope);
        setShowList(false);
        router.replace(ROUTES.ASSISTANT, undefined, { shallow: true });
    };

    const remove = (conversationSeq: number | null) =>
        openDialog('alert', {
            title: t('assistant.deleteTitle'),
            description: t('assistant.deleteDescription'),
            onClick: async () => {
                // TODO(ts): 목록 항목은 늘 seq 가 있다 — 서버 DTO 에 @NonNull 을 붙이면 Number() 를 뺀다
                const body = await deleteConversation(Number(conversationSeq));
                if (isApiError(body) || body?.code !== 200) {
                    showSnackbar(body?.message || t('assistant.failed'), 'error');
                    return;
                }
                setConversations(prev => prev.filter(c => c.conversationSeq !== conversationSeq));
                if (opened?.conversation.conversationSeq === conversationSeq) startNew();
            },
        });

    const openSource = async (source: ResourceRef) => {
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
            open(Number(c));
            return;
        }
        const entered = enterView();
        (async () => {
            const keys = parseScopeParam(scope);
            const details = await Promise.all(
                keys.map(k => getResourceDetail(k.resourceSeq, { ss: k.ss }))
            );
            const items = keys.flatMap((k, i): ScopeChipItem[] => {
                const detail = details[i];
                return detail
                    ? [
                          {
                              ...k,
                              name: detail.resourceName,
                              folder: detail.resourceType === 'FOLDER',
                          },
                      ]
                    : [];
            });
            if (view.current !== entered) return;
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

    // 답변이 늘어나는 동안 맨 아래를 따라간다 — 위로 올려 읽는 중이면 그대로 둔다
    useEffect(() => {
        const el = thread.current;
        if (!answering || !el) return;
        if (el.scrollHeight - el.scrollTop - el.clientHeight < 120) el.scrollTop = el.scrollHeight;
    }, [answering]);

    const onKeyDown = (e: KeyboardEvent<HTMLDivElement>) => {
        // 한글 조합 중 Enter 는 글자 확정이다
        if (e.key === 'Enter' && !e.shiftKey && !e.nativeEvent.isComposing) {
            e.preventDefault();
            ask(question, draftScope);
        }
    };

    if (documentAiEnabled === null) return null;

    const scope: ScopeChipItem[] = (opened ? opened.conversation.scope : draftScope) ?? [];
    const turns = opened?.turns ?? [];
    const listVisible = !isTabletOrMobile || showList;
    const rawExamples: unknown = t.raw('assistant.examples');
    const examples = Array.isArray(rawExamples)
        ? rawExamples.filter((e): e is string => typeof e === 'string')
        : [];

    return (
        <>
            <PageHead section="assistant" />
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
                                    ref={thread}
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
                                                    {examples.map(example => (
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
                                            {answering ? (
                                                <AnswerBubble>
                                                    <Typography
                                                        variant="body8"
                                                        color="text_80"
                                                        component="div"
                                                    >
                                                        {answering}
                                                    </Typography>
                                                </AnswerBubble>
                                            ) : (
                                                <Stack
                                                    direction="row"
                                                    alignItems="center"
                                                    gap={1.5}
                                                >
                                                    <CircularProgress size={18} />
                                                    <Typography variant="body7" color="text_60">
                                                        {t('assistant.asking')}
                                                    </Typography>
                                                </Stack>
                                            )}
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
