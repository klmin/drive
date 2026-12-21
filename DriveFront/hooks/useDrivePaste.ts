import { useCallback, type Dispatch, type SetStateAction } from 'react';
import { registerRecent } from '@/apis/recentApi';
import type { User } from '@/context/UserContext';
import type { Router } from '@/hooks/useRouter';
import type { ClipboardState } from '@/provider/ClipboardProvider';
import type { DialogProps } from '@/provider/DialogProvider';
import type { Schemas } from '@/types/api';
import type { Translate } from '@/types/i18n';
import type { ResourceItem } from '@/types/resource';
import api from '@/utils/api';
import { body, errorCodeOf, isApiError } from '@/utils/apiResponse';
import checkExists from '@/utils/checkExists';
import { malwareErrorMessage } from '@/utils/malware';

/** 화면이 이미 가진 것들을 받는다(라우터·클립보드·목록 재조회·선택·스낵바·다이얼로그) */
export type DrivePasteDeps = {
    router: Router;
    getClipboard: () => ClipboardState;
    getData: (isNewSearch?: boolean) => unknown;
    setCheckItems: Dispatch<SetStateAction<ResourceItem[]>>;
    showSnackbar: (message: string, severity?: 'success' | 'error') => void;
    t: Translate;
    user: User | null;
    openDialog: (type: string, props?: DialogProps) => Promise<unknown>;
};

export function useDrivePaste({
    router,
    getClipboard,
    getData,
    setCheckItems,
    showSnackbar,
    t,
    user,
    openDialog,
}: DrivePasteDeps): { onPasteFromClipboard: () => Promise<void> } {
    const onPasteFromClipboard = useCallback(async () => {
        const { items = [] } = getClipboard();
        // 쿼리는 키마다 하나로 보고 문자열로 다룬다(같은 키를 여러 번 넣는 화면이 없다)
        const pfs = (router.query.pfs || '') as string;

        // 1) 클립보드 비어있으면 return
        if (!items.length) {
            showSnackbar(t('clipboard.noItems'), 'error');
            return;
        }
        // 여기부터는 기존 onPaste 내용 그대로...
        // (공유 루트/최근/즐겨찾기 차단, 폴더 금지, 삭제 항목 금지, canEdit 검사 등등)
        // checkExists → copy API → recent 등록 → getData(true) → setCheckItems([])

        // 2) 붙여넣기 가능 여부 검사
        // - 현재 위치가 공유 문서함 root인 경우
        if (
            (router.pathname === '/shared' && !pfs) ||
            router.pathname === '/starred' ||
            router.pathname === '/recent'
        ) {
            return;
        }
        // - 폴더 복사 불가
        const hasFolder = items.some(it => it?.resourceType === 'FOLDER');
        if (hasFolder) {
            showSnackbar(t('clipboard.folderNotSupported'), 'error');
            return;
        }
        // - 휴지통에 있는 파일인 경우
        const hasDeleted = items.some(it => it?.deleteDate);
        if (hasDeleted) {
            showSnackbar(t('clipboard.cannotPasteDeletedItems'), 'error');
            return;
        }
        // - canEdit false 인 항목이 있으면 불가
        const hasNonCopyable = items.some(it => it?.canEdit === false);
        if (hasNonCopyable) {
            showSnackbar(t('clipboard.cannotCopySomeItems'), 'error');
            return;
        }

        // 3) targetFolder - 현재 위치
        const ss = (router.query.ss || '') as string;
        const targetFolder = {
            resourceSeq: pfs || '',
            sharedByUserSeq: ss || '',
            userSeq: ss || user?.userSeq || '',
        };

        try {
            for (const i of items) {
                // 파일만 복사 대상 (위에서 폴더 차단)
                const copyFunc = async () => {
                    const res = body(
                        await api.Post<Schemas['ApiResponseFileCopyResponse']>(
                            `files/${i.resourceSeq}/copy`,
                            {
                                // 타겟 폴더 ss
                                ts: targetFolder?.sharedByUserSeq || targetFolder?.userSeq,
                                // 원본 ss
                                ss: !targetFolder
                                    ? i?.userSeq
                                    : i?.sharedByUserSeq || i?.userSeq || undefined,
                                // 붙여넣기 하려는 폴더 (= 현재 위치)
                                pfs: targetFolder?.resourceSeq,
                            }
                        )
                    );

                    if (!isApiError(res) && res?.code === 201) {
                        // 최근 문서함 등록
                        if (i?.resourceType === 'FILE') {
                            // 생성 타입은 응답 필드를 모두 선택으로 둔다(1b 에서 정리)
                            const registered = await registerRecent(
                                res.data?.resourceSeq as number,
                                ss
                            );
                            if (!registered) {
                                showSnackbar(t('clipboard.pasteFail'), 'error');
                            }
                        }
                        showSnackbar(
                            t('clipboard.pasteSuccess', { count: items.length }),
                            'success'
                        );
                    } else {
                        showSnackbar(
                            malwareErrorMessage(errorCodeOf(res), t) ?? t('clipboard.pasteFail'),
                            'error'
                        );
                    }
                };

                // 4) 중복 검사 (원본이 아닌 붙여넣을 위치의 드라이브 기준으로 조회)
                const exists = await checkExists(
                    {
                        resourceName: i.resourceName,
                        resourceType: i.resourceType,
                        ss: targetFolder?.sharedByUserSeq || targetFolder?.userSeq,
                    },
                    pfs
                );

                if (typeof exists === 'object' && exists.resourceSeq) {
                    const userConfirmed = await openDialog('alert', {
                        title: t('duplicateDialog.text1', {
                            resourceName: i.resourceName ?? '',
                            resourceType: i.resourceType ?? '',
                            ss: ss || '',
                        }),
                        description: t('duplicateDialog.text2'),
                        buttonName: t('common.button.upload'),
                    });

                    if (userConfirmed) {
                        await copyFunc();
                    } else {
                        continue;
                    }
                } else if (exists) {
                    await copyFunc();
                }
            }
        } catch (err) {
            console.error(err);
            showSnackbar(t('clipboard.pasteFail'), 'error');
        } finally {
            await getData(true);
            setCheckItems([]);
        }
    }, [router.query.pfs, getClipboard, getData, setCheckItems, showSnackbar, t, user]);

    return { onPasteFromClipboard };
}
