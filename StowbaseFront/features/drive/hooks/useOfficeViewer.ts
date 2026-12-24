import { useCallback } from 'react';
import { useTranslations } from 'use-intl';
import { useUser } from '@/shared/context/UserContext';
import { useSnackbarContext } from '@/shared/provider/SnackbarProvider';
import useOfficeFeature from '@/features/drive/hooks/useOfficeFeature';
import { getResourceDetail } from '@/features/drive/apis/resourceApi';
import {
    getOfficeEditUrl,
    getOfficeViewUrl,
    type OfficeItem,
} from '@/features/drive/apis/webOfficeApi';
import { registerRecent } from '@/features/drive/apis/recentApi';
import { getItemExt } from '@/shared/constants/FILES';
import type { Schemas } from '@/types/api';
import type { ResourceItem } from '@/types/resource';
import {
    closePendingPopup,
    openDocumentWindow,
    openPendingPopup,
} from '@/features/drive/utils/documentWindow';

export type OpenOfficeViewerOptions = {
    /** 이미 읽은 상세 — 넘기면 상세 조회를 건너뛴다 */
    resource?: Schemas['ResourceDetailResponse'];
    /** 휴지통 파일 */
    deleted?: boolean;
    /** 편집 권한이 있으면 에디터로 */
    preferEdit?: boolean;
};

export type OfficeViewer = {
    isOfficeViewerTarget: (item: ResourceItem | null | undefined) => boolean;
    openOfficeViewer: (
        item: ResourceItem | null | undefined,
        options?: OpenOfficeViewerOptions
    ) => Promise<void>;
};

/** http TFO 오피스 열기 — 다이얼로그 대신 새 창으로 연다. 응답 후 창을 여는 방식은 편집 메뉴(handleEdit)와 동일 */
export default function useOfficeViewer(): OfficeViewer {
    const t = useTranslations();
    const user = useUser();
    const officeFeature = useOfficeFeature();
    const { showSnackbar } = useSnackbarContext();

    /** 뷰어 새 창으로 열 파일인지 — 오피스이고 TFO 주소가 http */
    const isOfficeViewerTarget = useCallback<OfficeViewer['isOfficeViewerTarget']>(
        item => item?.resourceType !== 'FOLDER' && officeFeature.previewInNewTab(getItemExt(item)),
        [officeFeature]
    );

    /**
     * 상세 조회 → 문서 주소 발급 → 새 창. resource 를 넘기면 상세 조회 생략, deleted 는 휴지통 파일.
     * preferEdit 이면 편집 권한이 있을 때 에디터, 없으면 뷰어로 연다.
     */
    const openOfficeViewer = useCallback<OfficeViewer['openOfficeViewer']>(
        async (item, { resource, deleted = false, preferEdit = false } = {}) => {
            const popup = openPendingPopup();
            const found =
                resource ??
                (await getResourceDetail(item?.resourceSeq, {
                    ss: item?.sharedByUserSeq || item?.userSeq,
                    d: deleted,
                }));
            const resourceSeq = found?.resourceSeq;
            if (!found || resourceSeq == null) {
                closePendingPopup(popup);
                showSnackbar(t('preview.fail'), 'error');
                return;
            }
            const detail: OfficeItem & Schemas['ResourceDetailResponse'] = {
                ...found,
                resourceSeq,
            };

            const openEditor =
                preferEdit &&
                !deleted &&
                detail.canEdit &&
                officeFeature.canEdit(getItemExt(detail));
            const documentUrl = openEditor
                ? await getOfficeEditUrl(detail, user)
                : await getOfficeViewUrl(detail, user);
            if (!documentUrl) {
                closePendingPopup(popup);
                showSnackbar(t('user.filePreview.toast.openDocumentFail'), 'error');
                return;
            }
            openDocumentWindow(documentUrl, popup);

            const registered = await registerRecent(
                detail.resourceSeq,
                detail.sharedByUserSeq || detail.userSeq || undefined
            );
            if (!registered) {
                showSnackbar(t('recent.register.fail'), 'error');
            }
        },
        [t, user, officeFeature, showSnackbar]
    );

    return { isOfficeViewerTarget, openOfficeViewer };
}
