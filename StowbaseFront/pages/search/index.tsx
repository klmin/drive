import Image from '@/shared/components/Image';
import Box from '@mui/material/Box';
import { useEffect, useRef, useState } from 'react';
import type { MouseEvent } from 'react';
import { Grid, IconButton, Stack, Typography } from '@mui/material';
import palette from '@/shared/theme/palette';
import { useRouter } from '@/shared/hooks/useRouter';
import { useUser } from '@/shared/context/UserContext';
import FilterDropdown from '@/shared/components/input/FilterSelect';
import type { FilterSelection } from '@/shared/components/input/FilterSelect';
import DriveDrawer from '@/features/drive/components/drive/DriveDrawer';
import DriveTable from '@/features/drive/components/drive/DriveTable';
import type { DriveRow } from '@/features/drive/components/drive/DriveRowCells';
import { useTranslations } from 'use-intl';
import { useSnackbarContext } from '@/shared/provider/SnackbarProvider';
import { useDialog } from '@/shared/provider/DialogProvider';
import api from '@/shared/utils/api';
import { getResourceDetail } from '@/features/drive/apis/resourceApi';
import {
    DocumentTagFilter,
    DocumentTypeFilter,
    RangeDateFilter,
    TypeFilter,
} from '@/shared/constants/FILTER';
import useWindowMessage from '@/shared/hooks/useWindowMessage';
import PageHead from '@/shared/components/PageHead';
import useDevice from '@/shared/hooks/useDevice';
import { useResources } from '@/features/drive/provider/ResourceProvider';
import { buildClearQuery, parseSearchFiltersFromParams } from '@/shared/utils/queryString';
import { getFileTypeNameByValue, getRangeNameByModifyDate } from '@/shared/utils/filter';
import type { DateRange } from '@/shared/utils/filter';
import { useDriveDownload } from '@/features/drive/hooks/useDriveDownload';
import { BaseTooltip } from '@/shared/components/tooltip/BaseTooltip';
import DriveActionIconMenuBar from '@/features/drive/components/TopActionIconMenuBar';
import { useVvh } from '@/shared/hooks/useVvh';
import useResourceListPatch from '@/features/drive/hooks/useResourceListPatch';
import useSyncedSelection from '@/features/drive/hooks/useSyncedSelection';
import useStarredToggle from '@/features/drive/hooks/useStarredToggle';
import useClientConfig from '@/shared/hooks/useClientConfig';
import AiAnswer from '@/features/drive/components/drive/AiAnswer';
import type { Schemas } from '@/types/api';
import { errorCodeOf, isApiError } from '@/shared/utils/apiResponse';

type ResourceListPage = Schemas['ApiResponseListResourceListResponse'];

/** 쿼리에서 읽은 필터 값 중 문자열만 — 고른 항목·배열이면 기본 문구를 쓴다 */
const asText = (value: FilterSelection) => (typeof value === 'string' ? value : undefined);

/** 기간 필터 값 — 쿼리에서 읽은 [시작, 끝] 만 기간으로 본다 */
const asDateRange = (value: FilterSelection): DateRange =>
    Array.isArray(value) ? value.map(v => String(v)) : null;

/** buildClearQuery 결과에서 URL 에 실을 수 있는 값만 남긴다 — 라우터 쿼리라 문자열·문자열 배열뿐이다 */
const toUrlQuery = (params: Record<string, unknown>): Record<string, string | string[]> =>
    Object.fromEntries(
        Object.entries(params).filter(
            (entry): entry is [string, string | string[]] =>
                typeof entry[1] === 'string' ||
                (Array.isArray(entry[1]) && entry[1].every(v => typeof v === 'string'))
        )
    );

export default function Search() {
    const t = useTranslations();
    const { openDialog } = useDialog();
    const { showSnackbar } = useSnackbarContext();
    const { isTabletOrMobile } = useDevice();
    const { refreshResources } = useResources();
    const { documentAiEnabled } = useClientConfig();

    const user = useUser();
    const router = useRouter();

    const tableAreaRef = useRef<HTMLDivElement>(null);
    const actionMenuAreaRef = useRef<HTMLDivElement>(null);
    const drawerRef = useRef<HTMLButtonElement>(null);
    const titleAreaRef = useRef<HTMLDivElement>(null);
    const [cursorId, setCursorId] = useState<number | null>(null);
    // 1페이지 재조회 시 증가시켜 테이블 스크롤을 맨 위로 되돌린다
    const [scrollResetKey, setScrollResetKey] = useState(0);
    const [cursorValue, setCursorValue] = useState<unknown>(null);
    const [cursorType, setCursorType] = useState<ResourceListPage['nextCursorType'] | null>(null);
    const [hasNext, setHasNext] = useState(false);

    const [drawerOpen, setDrawerOpen] = useState(false);
    const [checkItems, setCheckItems] = useState<DriveRow[]>([]);
    const [selectedDrive, setSelectedDrive] = useState<DriveRow | null>(null);

    const [resourceList, setResourceList] = useState<DriveRow[]>([]);

    // 목록 갱신 시 checkItems를 새 목록의 최신 객체로 재동기화(상태 불일치 방지)
    useSyncedSelection(resourceList, setCheckItems);
    // 중요문서함 토글처럼 한 행만 바뀌는 경우 전체 재조회 없이 그 행만 갱신
    const { patchItem, removeItem, listPatch } = useResourceListPatch(setResourceList);
    const [loading, setLoading] = useState(true);

    const [modifyDateFilterOpen, setModifyDateFilterOpen] = useState(false);
    const [typeFilterOpen, setTypeFilterOpen] = useState(false);
    const [userFilterOpen, setUserFilterOpen] = useState(false);
    const [documentTypeFilterOpen, setDocumentTypeFilterOpen] = useState(false);
    const [documentTagFilterOpen, setDocumentTagFilterOpen] = useState(false);
    // AI 분류 필터 — 고른 값은 URL 에만 둔다. 목록에 없는 값은 고르지 않은 것으로 본다
    const documentType = DocumentTypeFilter.find(f => f.value === router.query.dt);
    const documentTag = DocumentTagFilter.find(f => f.value === router.query.tg);

    const [fileType, setFileType] = useState<FilterSelection>(router.query.ft || undefined);
    const [userId, setUserId] = useState<FilterSelection>(router.query.oi || undefined);
    const [userName, setUserName] = useState<FilterSelection>(router.query.oin || undefined);
    const [modifyDate, setModifyDate] = useState<FilterSelection>(
        router.query.sd && router.query.ed ? [router.query.sd, router.query.ed] : undefined
    );
    // 상위 폴더 상세 — 지금은 화면에 쓰지 않지만 조회는 원래대로 한다
    const [, setResource] = useState<Schemas['ResourceDetailResponse'] | null>(null);
    const [isDragActive] = useState(false);

    const [cursorSearchCount, setCursorSearchCount] = useState(0);
    // 마지막으로 처리한 cursorSearchCount를 기록.
    // cursorId dependency 추가로 인해 cursorId 변경 시마다 effect가 재실행되는데,
    // 동일한 count에 대한 불필요한 API 중복 호출을 방지하기 위한 가드.
    const lastHandledCountRef = useRef(0);

    const areAllItemsStarred = checkItems.every(item => item?.isStarred);
    const rangeName = modifyDate ? getRangeNameByModifyDate(asDateRange(modifyDate)) : null;
    const dateFilterLabel = !modifyDate
        ? t('dateFilter.filterType')
        : rangeName?.startsWith('common.dateFilter.')
          ? t(rangeName)
          : rangeName;

    const handleDeleteDrive = async () => {
        // 성공한 항목만 목록에서 제거하기 위해 따로 모은다
        const deletedSeqs: (number | null | undefined)[] = [];

        try {
            for (const item of checkItems) {
                const res =
                    item.resourceType === 'FILE'
                        ? await api.Patch(`files/${item.resourceSeq}/delete`, {
                              ss: item?.sharedByUserSeq || item?.userSeq || undefined,
                          })
                        : await api.Patch(`folders/${item.resourceSeq}/delete`, {
                              ss: item?.sharedByUserSeq || item?.userSeq || undefined,
                          });
                if (!isApiError(res) && res?.status === 200) {
                    deletedSeqs.push(item.resourceSeq);
                    showSnackbar(t('moveToTrash.success'), 'success');
                } else if (isApiError(res) && res.code === 423) {
                    showSnackbar(t('lock.locked'), 'error');
                } else {
                    showSnackbar(t('moveToTrash.fail'), 'error');
                }
            }
        } catch {
            showSnackbar(t('moveToTrash.fail'), 'error');
        } finally {
            setCheckItems([]);
            // 목록 전체 재조회 대신 휴지통으로 옮겨진 행만 제거한다(스크롤 위치 유지)
            removeItem(deletedSeqs);
            refreshResources();
        }
    };

    // 다른 상단 액션 아이콘과 동일하게 선택 상태를 유지한다.
    // 목록은 해당 행만 갱신되고, checkItems는 useSyncedSelection이 최신 객체로 다시 맞춘다.
    const { toggleStarred } = useStarredToggle({
        patchItem,
        removeItem,
        reload: isNewSearch => getResources(isNewSearch),
    });

    const handleMultiStarred = (type: 'active' | 'unactive') =>
        toggleStarred(checkItems, {
            forceRemove: type === 'unactive',
            ss: typeof router.query.ss === 'string' ? router.query.ss : undefined,
        });

    const { handleDownload } = useDriveDownload({ t });

    const getResources = async (isNewSearch = false) => {
        const filters = parseSearchFiltersFromParams(router.query);
        const params = isNewSearch
            ? filters
            : { ...filters, ci: cursorId, cv: cursorValue, ct: cursorType, ps: 10 };

        const res = await api.Get<ResourceListPage>('resources', { params });

        if (!isApiError(res) && res?.status === 200) {
            const page = res.data;
            setHasNext(page?.hasNext ?? false);
            setCursorValue(
                !page?.nextCursorValue && router.query.sb === 'size' ? 0 : page?.nextCursorValue
            ); // 폴더인 경우 size 0
            setCursorType(page?.nextCursorType ?? null);
            setCursorId(page?.nextCursor ?? null);
            const newData = page?.data ?? [];
            if (isNewSearch) {
                setResourceList(newData);
                setScrollResetKey(k => k + 1);
            } else {
                setResourceList(prevList => [...prevList, ...newData]);
            }
        } else if (errorCodeOf(res) === 'REQUEST_013') {
            // 요청 수 제한(429) — 전체 검색은 사용자 분당 한도가 있다. 목록은 그대로 두고 안내만
            setHasNext(false);
            showSnackbar(t('search.tooManyRequests'), 'error');
        }
    };

    const getPfsResources = async () => {
        const pfs = router.query.pfs;
        if (typeof pfs !== 'string' || !pfs) return;
        const data = await getResourceDetail(pfs);

        if (data) {
            setResource(data);
        }
    };

    const handleResetFilters = async () => {
        setFileType(undefined);
        setUserId(undefined);
        setUserName(undefined);
        setModifyDate(undefined);
        const root = router.pathname;
        const queryParams = buildClearQuery(router.query);
        router.push({ pathname: root, query: toUrlQuery(queryParams) }, undefined, {
            shallow: true,
        });

        setCursorId(null);
    };

    const handleContainerMouseDown = (e: MouseEvent<HTMLDivElement>) => {
        const target = e.target instanceof Node ? e.target : null;
        const clickedInsideTable = tableAreaRef.current?.contains(target);
        const clickedInsideMenu = actionMenuAreaRef.current?.contains(target);
        const clickedInsideDrawer = drawerRef.current?.contains(target);
        const clickedInsideTitle = titleAreaRef.current?.contains(target);

        // 테이블 바깥 영역 & checkItems가 있다면
        if (
            !clickedInsideTable &&
            !clickedInsideMenu &&
            !clickedInsideDrawer &&
            !clickedInsideTitle &&
            checkItems.length > 0
        ) {
            setCheckItems([]);
        }
    };

    useEffect(() => {
        if (!cursorId) return;
        if (cursorSearchCount <= 0) return; // 다음 목록 요청인지
        if (lastHandledCountRef.current >= cursorSearchCount) return; // 불필요한 API 중복 호출 방지

        lastHandledCountRef.current = cursorSearchCount;
        getResources(false);
    }, [cursorSearchCount, cursorId]);

    useEffect(() => {
        if (!router.isReady) return;
        setCursorId(null);
        setCursorSearchCount(0); // 경로 변경 시 누적된 count 초기화 (이전 네비게이션 잔여값 제거)
        lastHandledCountRef.current = 0;

        getResources(true);
    }, [router.query]);

    useEffect(() => {
        if (!router.isReady) return;

        // 쿼리 변화 감지 시 필터 상태 갱신
        setFileType(router.query.ft || undefined);
        setUserId(router.query.oi || undefined);
        setUserName(router.query.oin || undefined);
        setModifyDate(
            router.query.sd && router.query.ed ? [router.query.sd, router.query.ed] : undefined
        );
    }, [router.query, router.isReady]);

    useEffect(() => {
        getPfsResources();
    }, [resourceList]);

    useEffect(() => {
        setTimeout(() => setLoading(false), 200);
    }, []);

    useVvh();

    useWindowMessage(() => getResources(true), 'stowbase_reload');

    return (
        <>
            <PageHead section="search" />

            <Box
                id={'container'}
                onMouseDown={handleContainerMouseDown}
                sx={{
                    width: '100%',
                    height: 'calc(var(--vvh, 1vh) * 100 - var(--app-banner-height, 0px))',
                    display: 'flex',
                    flexDirection: 'row',
                    position: 'relative',
                    justifyContent: 'space-between',
                    overflow: 'hidden',
                }}
            >
                <Box
                    sx={{
                        width: {
                            xs: '100%',
                            md: '100%',
                            midLg: drawerOpen ? 'calc(100% - 320px)' : '100%',
                        },
                        display: 'flex',
                        flexDirection: 'column',
                        position: 'relative',
                        pt: {
                            xs: 7,
                            md: 8,
                        },
                        pb: 16,
                        px: {
                            md: 12,
                            xs: 4,
                        },
                    }}
                >
                    {/* 위쪽 Path / 필터 / 버튼 영역 */}
                    <Stack
                        sx={{ width: '100%' }}
                        justifyContent={'flex-end'}
                        alignItems={'flex-end'}
                    >
                        {!drawerOpen && (
                            <BaseTooltip title={t('tooltip.viewDetails')}>
                                <IconButton
                                    ref={drawerRef}
                                    onClick={() => setDrawerOpen(!drawerOpen)}
                                    sx={{
                                        position: 'absolute',
                                        top: 16,
                                        right: 20,
                                        zIndex: 999,
                                        display: {
                                            xs: 'none',
                                            md: !drawerOpen ? 'flex' : 'none',
                                        },
                                    }}
                                >
                                    <Image
                                        src={'/common/ic-expander-left.svg'}
                                        alt={'left'}
                                        width={24}
                                        height={24}
                                    />
                                </IconButton>
                            </BaseTooltip>
                        )}
                    </Stack>
                    <Stack
                        direction={'row'}
                        gap={1}
                        sx={{ width: '100%' }}
                        justifyContent={'flex-start'}
                        alignItems={'center'}
                    >
                        <Box
                            ref={titleAreaRef}
                            sx={{
                                display: 'inline-flex',
                                alignItems: 'center',
                                gap: 1,
                            }}
                        >
                            <Box
                                sx={{
                                    width: { xs: 20, md: 24 },
                                    height: { xs: 20, md: 24 },
                                    position: 'relative',
                                }}
                            >
                                <Image src={'/menu/icon-ic-drive.svg'} alt="recent" fill />
                            </Box>
                            <Typography variant="h2_h5" component={'span'}>
                                {t('sidebar.search')}
                            </Typography>
                        </Box>
                    </Stack>

                    {checkItems.length > 0 ? (
                        <DriveActionIconMenuBar
                            page="search"
                            t={t}
                            router={router}
                            actionMenuAreaRef={actionMenuAreaRef}
                            checkItems={checkItems}
                            setCheckItems={setCheckItems}
                            openDialog={openDialog}
                            handleDownload={handleDownload}
                            handleMultiStarred={handleMultiStarred}
                            areAllItemsStarred={areAllItemsStarred}
                            handleDeleteDrive={handleDeleteDrive}
                            listPatch={listPatch}
                            reload={() => getResources(true)}
                        />
                    ) : (
                        <Grid
                            container
                            alignItems={'center'}
                            spacing={2}
                            sx={{ minHeight: 32 }}
                            mt={{
                                xs: 6,
                                md: 8,
                            }}
                            gap={{
                                md: 0.5,
                                xs: 3,
                            }}
                            mb={4}
                        >
                            <FilterDropdown
                                open={typeFilterOpen}
                                setOpen={setTypeFilterOpen}
                                placeholder={
                                    fileType
                                        ? t(`${getFileTypeNameByValue(asText(fileType))}`)
                                        : t('fileTypeFilter.filterType')
                                }
                                filterList={TypeFilter}
                                value={fileType}
                                type={'fileType'}
                                setValue={setFileType}
                            />
                            <FilterDropdown
                                open={userFilterOpen}
                                setOpen={setUserFilterOpen}
                                placeholder={asText(userName) || t('common.label.owner')}
                                filterList={[]}
                                value={userName ? userId : undefined}
                                type={'owner'}
                                setValue={setUserId}
                            />
                            <FilterDropdown
                                open={modifyDateFilterOpen}
                                setOpen={setModifyDateFilterOpen}
                                placeholder={dateFilterLabel ?? undefined}
                                type={'date'}
                                value={modifyDate}
                                setValue={setModifyDate}
                                filterList={RangeDateFilter}
                            />
                            {documentAiEnabled && (
                                <>
                                    <FilterDropdown
                                        open={documentTypeFilterOpen}
                                        setOpen={setDocumentTypeFilterOpen}
                                        placeholder={t('documentLabel.typeTitle')}
                                        filterList={DocumentTypeFilter}
                                        value={documentType}
                                        type={'documentType'}
                                        setValue={() => {}}
                                    />
                                    <FilterDropdown
                                        open={documentTagFilterOpen}
                                        setOpen={setDocumentTagFilterOpen}
                                        placeholder={t('documentLabel.tagTitle')}
                                        filterList={DocumentTagFilter}
                                        value={documentTag}
                                        type={'documentTag'}
                                        setValue={() => {}}
                                    />
                                </>
                            )}
                            {(userId ||
                                fileType ||
                                modifyDate ||
                                router.query.dt ||
                                router.query.tg) && (
                                <IconButton
                                    sx={{
                                        border: `1px solid ${palette.btn_border}`,
                                        width: 24,
                                        height: 24,
                                    }}
                                    onClick={handleResetFilters}
                                >
                                    <Image
                                        src={'/common/icon-ic-refresh.svg'}
                                        alt={'refresh'}
                                        width={16}
                                        height={16}
                                    />
                                </IconButton>
                            )}
                        </Grid>
                    )}
                    {documentAiEnabled &&
                        typeof router.query.sk === 'string' &&
                        router.query.sk && <AiAnswer question={router.query.sk} />}
                    {/* 스크롤 되는 메인 테이블 영역 */}
                    <Box
                        sx={{
                            flex: 1,
                            minHeight: 0,
                            overflow: 'auto',
                            outline: 'none',
                            pb: isTabletOrMobile ? '32px' : 0,
                        }}
                    >
                        {loading ? (
                            <Stack
                                sx={{ width: '100%', height: '88%' }}
                                alignItems="center"
                                justifyContent="center"
                            >
                                <Typography variant="body1" color="text_60">
                                    Loading...
                                </Typography>
                                {/* 필요시 CircularProgress 같은 스피너 */}
                            </Stack>
                        ) : resourceList.length > 0 ? (
                            /*
                                테이블 바깥 클릭 시 선택 해제를 위해 ref를 사용.
                                중간 래퍼에 height가 없으면 스크롤 기준이 깨져 커서 페이징이 연속 호출됨.
                                이를 방지하기 위해 height: '100%' 추가함
                            */
                            <Box ref={tableAreaRef} sx={{ height: '100%' }}>
                                <DriveTable
                                    data={resourceList}
                                    drawerOpen={drawerOpen}
                                    setDrawerOpen={setDrawerOpen}
                                    checkItems={checkItems}
                                    setCheckItems={setCheckItems}
                                    selectedDrive={selectedDrive}
                                    setSelectedDrive={setSelectedDrive}
                                    showLocation={true}
                                    showDate={true}
                                    showLike={true}
                                    showShare={true}
                                    getData={getResources}
                                    hasNext={hasNext}
                                    isDragActive={isDragActive}
                                    cursorSearchCount={cursorSearchCount}
                                    setCursorSearchCount={setCursorSearchCount}
                                    scrollResetKey={scrollResetKey}
                                    patchItem={patchItem}
                                    removeItem={removeItem}
                                    listPatch={listPatch}
                                />
                            </Box>
                        ) : (
                            <Stack
                                sx={{ width: '100%', mt: '143px' }}
                                justifyContent={'center'}
                                alignItems={'center'}
                            >
                                <Image
                                    src={'/drive/img-img-empty.svg'}
                                    alt={'img-img-empty'}
                                    width={120}
                                    height={120}
                                />
                                <Typography variant={'h3'} color={'text_80'} mt={4}>
                                    {t('search.text1')}
                                </Typography>
                                <Typography
                                    variant={'body5'}
                                    color={'text_60'}
                                    textAlign={'center'}
                                    mt={1}
                                >
                                    {t('search.text2')}
                                </Typography>
                            </Stack>
                        )}
                    </Box>
                    <Box sx={{ height: isTabletOrMobile ? '16px' : '64px', flexShrink: 0 }} />
                </Box>

                {/** Details */}
                {drawerOpen && (
                    <Box
                        sx={{
                            position: 'fixed', // 항상 화면 기준으로 고정
                            top: 'calc(64px + var(--app-banner-height, 0px))', // 상단 AppBar·배너 아래부터 시작
                            right: 0, // 오른쪽 끝에 붙이기
                            zIndex: 1200,
                        }}
                    >
                        <DriveDrawer
                            drawerOpen={drawerOpen}
                            setDrawerOpen={setDrawerOpen}
                            checkItems={checkItems}
                            user={user}
                        />
                    </Box>
                )}
            </Box>
        </>
    );
}
