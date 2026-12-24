import { useUser } from '@/shared/context/UserContext';
import { useDialog } from '@/shared/provider/DialogProvider';
import { useSnackbarContext } from '@/shared/provider/SnackbarProvider';
import { getResourceDetail } from '@/features/drive/apis/resourceApi';
import { useRouter } from '@/shared/hooks/useRouter';
import useOfficeViewer from '@/features/drive/hooks/useOfficeViewer';
import type { Translate } from '@/types/i18n';
import type { ResourceItem } from '@/types/resource';
import { isInfected } from '@/features/drive/utils/malware';

/** 업로드 다이얼로그 행 — 올린 위치(pfs)와 그때의 쿼리 */
type UploadedEntry = { pfs?: number | string | null; query?: { ss?: number | string | null } };

export type DrivePreview = {
    /** 폴더는 열고, 파일은 미리보기(휴지통 항목은 복원 안내). preferEdit 면 편집 가능한 오피스는 에디터로 */
    handlePreview: (item: ResourceItem, options?: { preferEdit?: boolean }) => Promise<void>;
    handleUploadDialogPreview: (item: UploadedEntry | null | undefined) => Promise<void>;
};

export function useDrivePreview({
    onClose = () => {},
    t,
    confirmRestore = true,
    handleRestore = () => {},
}: {
    onClose?: () => void;
    t: Translate;
    confirmRestore?: boolean;
    handleRestore?: (item: ResourceItem) => unknown;
}): DrivePreview {
    const user = useUser();
    const router = useRouter();
    const { showSnackbar } = useSnackbarContext();
    const { openDialog } = useDialog();
    const { isOfficeViewerTarget, openOfficeViewer } = useOfficeViewer();

    // preview 다이얼로그 열기
    const openPreviewDialog = (item: ResourceItem, preferEdit = false) => {
        openDialog('preview', { previewItem: item, user, preferEdit });
        onClose();
    };

    const handleDeletedPreview = (item: ResourceItem, isFile: boolean) => {
        if (!isFile) {
            openDialog('alert', {
                title: t('restoreBeforeViewDialog.folderText1'),
                description: t('restoreBeforeViewDialog.folderText2'),
                buttonName: t('common.action.restore'),
                onClick: () => handleRestore(item),
            });
        } else if (isOfficeViewerTarget(item)) {
            openOfficeViewer(item, { deleted: true });
        } else {
            openPreviewDialog(item);
        }

        onClose();
    };

    /** 폴더 이동 처리 (default / upload 모드) */
    const navigateToFolder = (item: ResourceItem, mode: 'default' | 'upload' = 'default') => {
        const ss = item.sharedByUserSeq || item.userSeq || '';
        const isOrgLink = router.query.st === 'ORG_LINK';

        let root;

        if (mode === 'upload') {
            // 업로드 다이얼로그 판단 기준
            root = ss === user?.userSeq ? '/drive' : '/shared';
        } else {
            root =
                router.pathname === '/shared' || item.resourceLocation === 'SHARE'
                    ? '/shared'
                    : '/drive';
        }

        let path = `${root}?pfs=${item.resourceSeq}&ss=${ss}`;
        if (isOrgLink) path += '&st=ORG_LINK';
        router.push(path);
        onClose();
    };

    // ------------------------------------------------------------------------------------
    // 일반 프리뷰 — preferEdit(이름 클릭·더블클릭)면 편집 권한 있는 http 오피스는 에디터로
    const handlePreview: DrivePreview['handlePreview'] = async (
        item,
        { preferEdit = false } = {}
    ) => {
        const isFile = item.resourceType === 'FILE';
        const isDeleted = !!item?.deleteDate;

        // 휴지통 리소스인 경우
        if (confirmRestore && isDeleted) {
            return handleDeletedPreview(item, isFile);
        }

        // 폴더 열기
        if (!isFile) {
            return navigateToFolder(item, 'default');
        }

        // 악성코드가 발견된 파일 — 서버가 열기를 막으므로 미리 알린다(오피스 새 창이 빈 화면으로 뜨지 않게)
        if (isInfected(item)) {
            showSnackbar(t('malware.blocked'), 'error');
            return onClose();
        }

        // 파일 프리뷰 — http TFO 오피스는 다이얼로그 대신 새 창
        if (isOfficeViewerTarget(item)) {
            onClose();
            return openOfficeViewer(item, { preferEdit });
        }
        openPreviewDialog(item, preferEdit);
        onClose();
    };

    // 업로드 다이얼로그 프리뷰
    const handleUploadDialogPreview: DrivePreview['handleUploadDialogPreview'] = async item => {
        try {
            const result = await getResourceDetail(item?.pfs, { ss: item?.query?.ss });

            if (!result) {
                showSnackbar(t('preview.fail'), 'error');
                return;
            }
            const isFile = result.resourceType === 'FILE';

            if (!isFile) {
                return navigateToFolder(result, 'upload');
            }

            if (isOfficeViewerTarget(result)) {
                return openOfficeViewer(result, { resource: result, preferEdit: true });
            }
            return openPreviewDialog(result, true);
        } catch (e) {
            console.error(e);
            showSnackbar(t('preview.fail'), 'error');
        }
    };

    return { handlePreview, handleUploadDialogPreview };
}
