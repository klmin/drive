import { useEffect, useState, useCallback } from 'react';
import { useRouter } from '@/shared/hooks/useRouter';
import Box from '@mui/material/Box';
import { Stack, Typography } from '@mui/material';
import { useTranslations } from 'use-intl';
import api from '@/shared/utils/api';
import { getResourceDetail } from '@/features/drive/apis/resourceApi';
import { parseShareFolderFiltersFromParams } from '@/shared/utils/queryString';
import ShareFolderTable from '@/features/drive/components/s/ShareFolderTable';
import ShareFolderPath from '@/features/drive/components/s/ShareFolderPath';
import PageHead from '@/shared/components/PageHead';
import Image from '@/shared/components/Image';
import { useVvh } from '@/shared/hooks/useVvh';
import { isApiError } from '@/shared/utils/apiResponse';
import type { Schemas } from '@/types/api';
import type { SharePathItem } from '@/features/drive/components/s/ShareFolderPath';
import type { ShareRow } from '@/features/drive/components/s/ShareRowCells';

type ResourcePage = Schemas['ApiResponseListResourceListResponse'];

const queryText = (value: string | string[] | undefined) =>
    typeof value === 'string' ? value : undefined;

export default function ShareFolder() {
    const router = useRouter();
    const t = useTranslations();

    // { resourceSeq, resourceName } 배열 — 루트부터 현재 폴더까지
    const [pathStack, setPathStack] = useState<SharePathItem[]>([]);

    const [fileList, setFileList] = useState<ShareRow[]>([]);
    const [hasNext, setHasNext] = useState(false);
    const [cursorId, setCursorId] = useState<ResourcePage['nextCursor'] | null>(null);
    const [cursorValue, setCursorValue] = useState<unknown>(null);
    const [cursorType, setCursorType] = useState<ResourcePage['nextCursorType'] | null>(null);
    const [loading, setLoading] = useState(true);
    const [cursorSearchCount, setCursorSearchCount] = useState(0);

    // 최초 진입 시 pfs에 해당하는 폴더명 조회해서 스택 초기화
    useEffect(() => {
        if (!router.isReady || !router.query.pfs) return;
        if (pathStack.length > 0) return;

        const pfs = queryText(router.query.pfs);
        if (!pfs) return;

        getResourceDetail(pfs, { ss: queryText(router.query.ss) }).then(data => {
            if (data) {
                setPathStack([{ resourceSeq: data.resourceSeq, resourceName: data.resourceName }]);
            }
        });
    }, [router.isReady, router.query.pfs]);

    const getListItems = useCallback(
        async (isNewSearch = false) => {
            let params: Record<string, unknown> = parseShareFolderFiltersFromParams(router.query);
            if (!params.pfs) return;

            if (!isNewSearch) {
                params = { ...params, ci: cursorId, cv: cursorValue, ct: cursorType };
            }

            const res = await api.Get<ResourcePage>('resources', { params });
            if (!isApiError(res) && res?.status === 200) {
                const page = res.data;
                setHasNext(page?.hasNext ?? false);
                setCursorId(page?.nextCursor);
                setCursorValue(
                    !page?.nextCursorValue && router.query.sb === 'size' ? 0 : page?.nextCursorValue
                );
                setCursorType(page?.nextCursorType);
                const rows = page?.data ?? [];
                if (isNewSearch) {
                    setFileList(rows);
                } else {
                    setFileList(prev => [...prev, ...rows]);
                }
            }
        },
        [router.query, cursorId, cursorValue, cursorType]
    );

    useEffect(() => {
        if (!router.isReady || !router.query.pfs) return;
        getListItems(true).finally(() => setLoading(false));
    }, [router.isReady, router.query]);

    // 목록에서 폴더 클릭 → 스택에 push하고 이동
    const handleFolderClick = useCallback(
        (item: ShareRow) => {
            setPathStack(prev => [
                ...prev,
                { resourceSeq: item.resourceSeq ?? null, resourceName: item.resourceName ?? null },
            ]);
            router.push({
                pathname: '/s/folder',
                query: { pfs: item.resourceSeq, ss: router.query.ss },
            });
        },
        [router]
    );

    // breadcrumb 클릭 → 해당 위치까지 스택을 slice하고 이동
    const handleBreadcrumbClick = useCallback(
        (item: SharePathItem, index: number) => {
            setPathStack(prev => prev.slice(0, index + 1));
            router.push({
                pathname: '/s/folder',
                query: { pfs: item.resourceSeq, ss: router.query.ss },
            });
        },
        [router]
    );

    useVvh();

    return (
        <>
            <PageHead section="sharedFolder" />
            <Box
                sx={{
                    width: '100%',
                    height: 'calc(var(--vvh, 1vh) * 100)',
                    display: 'flex',
                    flexDirection: 'column',
                    pt: { xs: 7, md: 8 },
                    pb: 16,
                    px: { xs: 4, md: 12 },
                    overflow: 'hidden',
                }}
            >
                <ShareFolderPath
                    img={<Image src={'/menu/icon-ic-share.svg'} alt="folder" fill />}
                    pathStack={pathStack}
                    onItemClick={handleBreadcrumbClick}
                />

                <Box sx={{ flex: 1, overflow: 'auto', mt: 4 }}>
                    {loading ? (
                        <Stack
                            sx={{ width: '100%', height: '100%' }}
                            alignItems="center"
                            justifyContent="center"
                        >
                            <Typography variant="body1" color="text_60">
                                Loading...
                            </Typography>
                        </Stack>
                    ) : fileList.length > 0 ? (
                        <ShareFolderTable
                            data={fileList}
                            hasNext={hasNext}
                            cursorSearchCount={cursorSearchCount}
                            setCursorSearchCount={setCursorSearchCount}
                            onFolderClick={handleFolderClick}
                        />
                    ) : (
                        <Stack
                            sx={{ width: '100%', height: '80%' }}
                            alignItems="center"
                            justifyContent="center"
                            flexDirection="column"
                        >
                            <Image
                                src={'/drive/img-img-empty.svg'}
                                alt={'empty'}
                                width={120}
                                height={120}
                            />
                            <Typography variant="h3" color="text_80" mt={4}>
                                {t('Shared.text1')}
                            </Typography>
                        </Stack>
                    )}
                </Box>
            </Box>
        </>
    );
}
