import Image from '@/shared/components/Image';
import Box from '@mui/material/Box';
import { useCallback, useEffect, useRef, useState } from 'react';
import type { KeyboardEvent, MouseEvent } from 'react';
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
import { isApiError } from '@/shared/utils/apiResponse';
import type { Schemas } from '@/types/api';
import { getResourceDetail } from '@/features/drive/apis/resourceApi';
import { RangeDateFilter, TypeFilter } from '@/shared/constants/FILTER';
import PageHead from '@/shared/components/PageHead';
import FileDropZone from '@/features/drive/components/FileDropZone';
import type { DroppedItems } from '@/features/drive/components/FileDropZone';
import type { UploadNode } from '@/features/drive/components/dialog/UploadDialog';
import Path from '@/features/drive/components/Path';
import type { PathResource } from '@/features/drive/components/Path';
import useDevice from '@/shared/hooks/useDevice';
import { useResources } from '@/features/drive/provider/ResourceProvider';
import UploadBox from '@/features/drive/components/UploadBox';
import useWindowMessage from '@/shared/hooks/useWindowMessage';
import { buildClearQuery, parseSharedFiltersFromParams } from '@/shared/utils/queryString';
import { getFileTypeNameByValue, getRangeNameByModifyDate } from '@/shared/utils/filter';
import type { DateRange } from '@/shared/utils/filter';
import { useClipboard } from '@/features/drive/provider/ClipboardProvider';
import { useDrivePaste } from '@/features/drive/hooks/useDrivePaste';
import { useDriveDownload } from '@/features/drive/hooks/useDriveDownload';
import { BaseTooltip } from '@/shared/components/tooltip/BaseTooltip';
import DriveActionIconMenuBar from '@/features/drive/components/TopActionIconMenuBar';
import { useVvh } from '@/shared/hooks/useVvh';
import StyledDriveContextMenu from '@/features/drive/components/DriveContextMenu';
import type { DriveContextMenuState } from '@/features/drive/components/DriveContextMenu';
import useResourceListPatch from '@/features/drive/hooks/useResourceListPatch';
import useSyncedSelection from '@/features/drive/hooks/useSyncedSelection';
import useStarredToggle from '@/features/drive/hooks/useStarredToggle';

type ResourcePage = Schemas['ApiResponseListResourceListResponse'];

/** 드롭한 파일·폴더로 만드는 업로드 트리 — 파일 노드는 children 이 없다 */
type DropNode = { name: string; type: 'file' | 'folder'; children?: DropNode[]; file: File | null };

const toUploadNodes = (nodes: DropNode[]): UploadNode[] =>
    nodes.map(node =>
        node.type === 'file' && node.file
            ? { name: node.name, type: 'file', file: node.file }
            : {
                  name: node.name,
                  type: 'folder',
                  file: null,
                  children: toUploadNodes(node.children ?? []),
              }
    );

/** 쿼리 값 하나 — 같은 키가 여러 번 오면(배열) 쓰지 않는다 */
const queryText = (value: string | string[] | undefined) =>
    typeof value === 'string' ? value : undefined;

const asText = (value: FilterSelection) => (typeof value === 'string' ? value : undefined);

/** 쿼리에서 읽은 [시작, 끝]만 기간 이름 찾기에 쓴다(고른 항목이면 '직접 입력' 이름) */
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

function isTextEditingTarget(el: EventTarget | null) {
    if (!(el instanceof HTMLElement)) return false;
    const tag = el.tagName.toLowerCase();
    if (tag === 'textarea') return true;
    if (el.isContentEditable) return true;
    if (!(el instanceof HTMLInputElement)) return false;
    const type = (el.type || '').toLowerCase();
    return [
        'text',
        'search',
        'email',
        'url',
        'tel',
        'password',
        'number',
        'date',
        'datetime-local',
        'month',
        'time',
        'week',
    ].includes(type);
}

export default function Shared() {
    const t = useTranslations();
    const { openDialog } = useDialog();
    const { showSnackbar } = useSnackbarContext();
    const { isMobile, isTabletOrMobile } = useDevice();
    const { refreshResources } = useResources();

    const user = useUser();
    const router = useRouter();

    const tableAreaRef = useRef<HTMLDivElement>(null);
    const actionMenuAreaRef = useRef<HTMLDivElement>(null);
    const drawerRef = useRef<HTMLButtonElement>(null);
    const titleAreaRef = useRef<HTMLDivElement>(null);
    const [cursorId, setCursorId] = useState<ResourcePage['nextCursor'] | null>(null);
    // 1페이지 재조회 시 증가시켜 테이블 스크롤을 맨 위로 되돌린다
    const [scrollResetKey, setScrollResetKey] = useState(0);
    const [cursorValue, setCursorValue] = useState<unknown>(null);
    const [cursorType, setCursorType] = useState<ResourcePage['nextCursorType'] | null>(null);
    const [hasNext, setHasNext] = useState(false);

    const [drawerOpen, setDrawerOpen] = useState(false);
    const [checkItems, setCheckItems] = useState<DriveRow[]>([]);
    const [selectedDrive, setSelectedDrive] = useState<unknown>(null);

    const [loading, setLoading] = useState(true);
    const [sharedList, setSharedList] = useState<DriveRow[]>([]);

    // 목록 갱신 시 checkItems를 새 목록의 최신 객체로 재동기화(상태 불일치 방지)
    useSyncedSelection(sharedList, setCheckItems);
    // 중요문서함 토글처럼 한 행만 바뀌는 경우 전체 재조회 없이 그 행만 갱신
    // 현재 폴더 기준 목록이므로 이동된 항목은 목록에서 빠진다
    const { patchItem, removeItem, listPatch } = useResourceListPatch(setSharedList, {
        folderScoped: true,
    });

    const [modifyDateFilterOpen, setModifyDateFilterOpen] = useState(false);
    const [typeFilterOpen, setTypeFilterOpen] = useState(false);
    const [userFilterOpen, setUserFilterOpen] = useState(false);

    const [fileType, setFileType] = useState<FilterSelection>(router.query.ft || undefined);
    const [userId, setUserId] = useState<FilterSelection>(router.query.oi || undefined);
    const [userName, setUserName] = useState<FilterSelection>(router.query.oin || undefined);
    const [modifyDate, setModifyDate] = useState<FilterSelection>(
        router.query.sd && router.query.ed ? [router.query.sd, router.query.ed] : undefined
    );
    const [resource, setResource] = useState<PathResource>({});
    const [isDragActive, setIsDragActive] = useState(false);

    const [menuState, setMenuState] = useState<DriveContextMenuState & { selectedRow: null }>({
        visible: false,
        top: 0,
        left: 0,
        selectedRow: null,
    });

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
          : (rangeName ?? undefined);

    const shareType = queryText(router.query.st);
    const isSharedRoot = router.asPath.startsWith('/shared') && !router.query.pfs;

    // 클립보드
    const { getClipboard } = useClipboard();
    const rootRef = useRef<HTMLDivElement>(null);

    const handleEmptyAreaContextMenu = (e: MouseEvent) => {
        // 공유 문서함 루트에서는 빈 영역 클릭 시 드라이브 메뉴 표시x
        if (isSharedRoot) return;

        e.preventDefault();
        setMenuState({
            visible: true,
            top: e.clientY,
            left: e.clientX,
            selectedRow: null,
        });
    };

    const { handleDownload } = useDriveDownload({ t });

    // 다른 상단 액션 아이콘과 동일하게 선택 상태를 유지한다.
    // 목록은 해당 행만 갱신되고, checkItems는 useSyncedSelection이 최신 객체로 다시 맞춘다.
    const { toggleStarred } = useStarredToggle({
        patchItem,
        removeItem,
        reload: isNewSearch => getListItems(isNewSearch),
    });

    const handleMultiStarred = (type: 'active' | 'unactive') =>
        toggleStarred(checkItems, {
            forceRemove: type === 'unactive',
            ss: queryText(router.query.ss),
        });

    const getListItems = async (isNewSearch = false) => {
        let params: Record<string, unknown> = parseSharedFiltersFromParams(router.query);
        if (!isNewSearch) {
            params = {
                ...params,
                ci: cursorId,
                cv: cursorValue,
                ct: cursorType,
                ps: 10,
            };
        }

        const res = await api.Get<ResourcePage>(router.query.pfs ? 'resources' : 'shared', {
            params,
        });

        if (!isApiError(res) && res?.status === 200) {
            const page = res.data;
            setHasNext(page?.hasNext ?? false);
            setCursorValue(
                !page?.nextCursorValue && router.query.sb === 'size' ? 0 : page?.nextCursorValue
            ); // 폴더인 경우 size 0
            setCursorType(page?.nextCursorType);
            setCursorId(page?.nextCursor);
            const newData = page?.data ?? [];
            if (isNewSearch) {
                setSharedList(newData);
                setScrollResetKey(k => k + 1);
            } else {
                setSharedList(prevList => [...prevList, ...newData]);
            }
        }
    };

    const getPfsResources = async () => {
        const pfs = queryText(router.query.pfs);
        if (!pfs) return;
        const data = await getResourceDetail(pfs, { ss: queryText(router.query.ss) });

        if (data) {
            setResource(data);
        }
    };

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

    const handleFilesDropped = ({ files, folders: droppedFolders }: DroppedItems) => {
        if (!router.query.pfs) return;
        const allFileObjects = [...files];
        const allFolderPaths = droppedFolders.map(f => f.path);

        const rootNodes: DropNode[] = [];

        const findOrCreateNode = (part: string, parentNode: DropNode | null): DropNode => {
            const children = parentNode ? (parentNode.children ??= []) : rootNodes;
            let node = children.find(child => child.name === part);

            if (!node) {
                node = {
                    name: part,
                    type: 'folder',
                    children: [],
                    file: null,
                };
                children.push(node);
            }
            return node;
        };

        allFileObjects.forEach(file => {
            const path = file.webkitRelativePath || file.name;
            const parts = path.split('/');
            let currentNode: DropNode | null = null;

            parts.forEach((part, index) => {
                const node = findOrCreateNode(part, currentNode);
                currentNode = node;
                if (index === parts.length - 1) {
                    node.type = 'file';
                    node.file = file;
                    delete node.children;
                }
            });
        });

        allFolderPaths.forEach(path => {
            const parts = path.split('/');
            let currentNode: DropNode | null = null;
            parts.forEach(part => {
                currentNode = findOrCreateNode(part, currentNode);
            });
        });

        if (rootNodes.find(u => u?.type === 'folder') && isMobile) {
            return;
        }

        openDialog('uploadFiles', {
            uploadItems: toUploadNodes(rootNodes),
            reload: () => getListItems(true),
        });
    };

    const { onPasteFromClipboard } = useDrivePaste({
        router,
        getClipboard,
        getData: getListItems,
        setCheckItems,
        showSnackbar,
        t,
        user,
        openDialog,
    });

    const handleKeyDownGlobal = useCallback(
        (e: KeyboardEvent<HTMLDivElement>) => {
            if (isTextEditingTarget(e.target)) return;
            const withCtrlOrCmd = e.metaKey || e.ctrlKey;
            const key = e.key.length === 1 ? e.key.toLowerCase() : e.key;
            if (withCtrlOrCmd && key === 'v') {
                e.preventDefault();
                onPasteFromClipboard();
            }
        },
        [onPasteFromClipboard]
    );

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

    const handleContainerMouseDown = (e: MouseEvent) => {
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
        getListItems(false);
    }, [cursorSearchCount, cursorId]);

    useEffect(() => {
        if (!router.isReady) return;
        setCursorId(null);
        setCursorSearchCount(0); // 경로 변경 시 누적된 count 초기화 (이전 네비게이션 잔여값 제거)
        lastHandledCountRef.current = 0;

        getListItems(true);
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
    }, [sharedList]);

    useEffect(() => {
        rootRef.current?.focus?.();
    }, [router.asPath]);

    useEffect(() => {
        setTimeout(() => setLoading(false), 200);
    }, []);

    useVvh();

    useWindowMessage(() => getListItems(true), 'stowbase_reload');

    return (
        <>
            <PageHead section="shared" />
            <FileDropZone
                onFilesDropped={handleFilesDropped}
                isDragActive={isDragActive}
                setIsDragActive={setIsDragActive}
            >
                <Box
                    id={'container'}
                    onContextMenu={e => {
                        e.preventDefault();
                        handleEmptyAreaContextMenu(e);
                    }}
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
                    <StyledDriveContextMenu
                        menuState={menuState}
                        onClose={() => setMenuState({ ...menuState, visible: false })}
                        reload={getListItems}
                    />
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
                            <Path
                                titleAreaRef={titleAreaRef}
                                title={t('common.label.shared')}
                                pathName={'/shared'}
                                img={<Image src={'/menu/icon-ic-share.svg'} alt="shared" fill />}
                                resource={resource}
                                shareType={shareType}
                            />
                        </Stack>
                        {checkItems.length > 0 ? (
                            <DriveActionIconMenuBar
                                page="shared"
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
                                reload={() => getListItems(true)}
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
                                    placeholder={dateFilterLabel}
                                    type={'date'}
                                    value={modifyDate}
                                    setValue={setModifyDate}
                                    filterList={RangeDateFilter}
                                />
                                {(userId || fileType || modifyDate) && (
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

                        {/* 스크롤 되는 메인 테이블 영역 */}
                        <Box
                            ref={rootRef}
                            tabIndex={0}
                            onKeyDown={handleKeyDownGlobal}
                            onMouseDown={e => {
                                if (!isTextEditingTarget(e.target)) rootRef.current?.focus?.();
                            }}
                            sx={{
                                flex: 1,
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
                            ) : sharedList.length > 0 ? (
                                /*
                                    테이블 바깥 클릭 시 선택 해제를 위해 ref를 사용.
                                    중간 래퍼에 height가 없으면 스크롤 기준이 깨져 커서 페이징이 연속 호출됨.
                                    이를 방지하기 위해 height: '100%' 추가함
                                 */
                                <Box ref={tableAreaRef} sx={{ height: '100%' }}>
                                    <DriveTable
                                        data={sharedList}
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
                                        isShouldShare={true}
                                        getData={getListItems}
                                        hasNext={hasNext}
                                        isDragActive={isDragActive}
                                        cursorSearchCount={cursorSearchCount}
                                        setCursorSearchCount={setCursorSearchCount}
                                        scrollResetKey={scrollResetKey}
                                        shareType={shareType}
                                        patchItem={patchItem}
                                        removeItem={removeItem}
                                        listPatch={listPatch}
                                    />
                                </Box>
                            ) : (
                                <Stack
                                    sx={{ width: '100%', height: '88%' }}
                                    alignItems={'center'}
                                    position={'relative'}
                                >
                                    <UploadBox isDragActive={router.query.pfs && isDragActive} />
                                    <Stack
                                        flexDirection={'column'}
                                        alignItems={'center'}
                                        pt={'143px'}
                                    >
                                        <Image
                                            src={'/drive/img-img-empty.svg'}
                                            alt={'img-img-empty'}
                                            width={120}
                                            height={120}
                                        />
                                        <Typography variant={'h3'} color={'text_80'} mt={4}>
                                            {t('Shared.text1')}
                                        </Typography>
                                        <Typography
                                            variant={'body5'}
                                            color={'text_60'}
                                            textAlign={'center'}
                                            mt={1}
                                        >
                                            {t('Shared.text2')}
                                        </Typography>
                                    </Stack>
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
            </FileDropZone>
        </>
    );
}
