import { useEffect, useLayoutEffect, useMemo, useRef, useState } from 'react';
import type { CSSProperties, Dispatch, ReactNode, SetStateAction } from 'react';
import { MenuItem, Stack, Typography } from '@mui/material';
import type { MenuItemProps } from '@mui/material';
import { useTranslations } from 'use-intl';
import { useDialog } from '@/shared/provider/DialogProvider';
import palette from '@/shared/theme/palette';
import { useRouter } from '@/shared/hooks/useRouter';
import { useSnackbarContext } from '@/shared/provider/SnackbarProvider';
import { getItemExt, isIntellectFile } from '@/shared/constants/FILES';
import { getOfficeEditUrl } from '@/features/drive/apis/webOfficeApi';
import { getResourceDetail } from '@/features/drive/apis/resourceApi';
import { registerRecent } from '@/features/drive/apis/recentApi';
import checkDevice from '@/shared/utils/etc';
import { hasLockedFile } from '@/features/drive/utils/resourceUtils';
import { useDriveDownload } from '@/features/drive/hooks/useDriveDownload';
import { getIntellectUrl } from '@/features/drive/apis/intellectApi';
import {
    closePendingPopup,
    openDocumentWindow,
    openPendingPopup,
} from '@/features/drive/utils/documentWindow';
import useClientConfig from '@/shared/hooks/useClientConfig';
import useOfficeFeature from '@/features/drive/hooks/useOfficeFeature';
import useOfficeViewer from '@/features/drive/hooks/useOfficeViewer';
import { useUser } from '@/shared/context/UserContext';
import { formatShortcut } from '@/shared/utils/platform';
import type { Schemas } from '@/types/api';
import type { ShareRow } from '@/features/drive/components/s/ShareRowCells';

/** 공유 링크 목록의 우클릭 메뉴 위치와 우클릭한 행 */
export type ShareContextMenuState = {
    visible: boolean;
    top: number;
    left: number;
    selectedRow: ShareRow | null;
};

export type ShareContextMenuProps = {
    menuState: ShareContextMenuState;
    onClose: () => void;
    checkItems: ShareRow[];
    /** 표가 넘기지만 메뉴에서는 쓰지 않는다 */
    setCheckItems?: Dispatch<SetStateAction<ShareRow[]>>;
};

/** 편집으로 열 상세 — 번호가 있어야 오피스·최근 문서함에 넘길 수 있다 */
type EditableDetail = Schemas['ResourceDetailResponse'] & { resourceSeq: number };

type CustomMenuItemProps = Omit<MenuItemProps, 'children'> & {
    text: ReactNode;
    keyText?: ReactNode;
};

const menuStyles: CSSProperties = {
    position: 'fixed',
    zIndex: 1202,
    minWidth: 220,
    borderRadius: '6px',
    boxShadow: `0 1px 10px 0 ${palette.divider_12}`,
    border: `1px solid ${palette.control_border_normal}`,
    backgroundColor: palette.btn_white_bg_normal,
    padding: '8px 0',
    listStyle: 'none',
    margin: 0,
};

function CustomMenuItem({ text, keyText, ...props }: CustomMenuItemProps) {
    return (
        <MenuItem {...props} sx={{ width: '100%', px: 3 }}>
            <Stack
                sx={{ width: '100%' }}
                direction="row"
                justifyContent="space-between"
                alignItems="center"
            >
                <Typography variant="body5" color="text_80">
                    {text}
                </Typography>
                <Typography variant="body9" color="text_60">
                    {keyText}
                </Typography>
            </Stack>
        </MenuItem>
    );
}

export default function ShareContextMenu({
    menuState,
    onClose,
    checkItems,
}: ShareContextMenuProps) {
    const menuRef = useRef<HTMLUListElement>(null);
    const t = useTranslations();
    const router = useRouter();
    const { openDialog } = useDialog();
    const { showSnackbar } = useSnackbarContext();
    const { intellectEnabled } = useClientConfig();
    const officeFeature = useOfficeFeature();
    const { isOfficeViewerTarget, openOfficeViewer } = useOfficeViewer();
    const user = useUser();
    const device = checkDevice();

    const [position, setPosition] = useState({ top: menuState.top, left: menuState.left });

    const { handleDownload } = useDriveDownload({ onClose, t });

    const items = useMemo<ShareRow[]>(
        () =>
            checkItems?.length > 1
                ? checkItems
                : menuState.selectedRow
                  ? [menuState.selectedRow]
                  : [],
        [menuState.selectedRow, checkItems]
    );

    const item = items?.[0];

    const ss = router.query.ss ?? '';

    const isFolder = item?.resourceType === 'FOLDER';
    const isNotOffice = !officeFeature.canEdit(getItemExt(item));
    const isNotIntellect = item ? !isIntellectFile(getItemExt(item)) : true;
    const isIntellect = item ? isIntellectFile(getItemExt(item)) : false;
    const isLocked = item ? hasLockedFile(items) : false;

    const handlePreview = () => {
        if (isFolder) {
            const query: Record<string, string | string[]> = { ss };
            if (item.resourceSeq != null) query.pfs = String(item.resourceSeq);
            router.push({ pathname: '/s/folder', query });
        } else if (isOfficeViewerTarget(item)) {
            // http TFO 오피스는 다이얼로그 대신 뷰어 새 창
            openOfficeViewer(item);
        } else {
            openDialog('preview', {
                previewItem: item,
                user: user,
            });
        }
        onClose();
    };

    /** 편집할 상세 — 번호 없는 상세는 열 수 없어 조회 실패와 같게 본다 */
    const fetchEditableDetail = async (): Promise<EditableDetail | undefined> => {
        const detail = await getResourceDetail(item?.resourceSeq, {
            ss: item?.sharedByUserSeq || item?.userSeq,
        });
        return detail && detail.resourceSeq != null
            ? { ...detail, resourceSeq: detail.resourceSeq }
            : undefined;
    };

    const handleEdit = async () => {
        const popup = openPendingPopup();
        const previewResource = await fetchEditableDetail();
        if (!previewResource) {
            closePendingPopup(popup);
            return;
        }

        if (isIntellect && previewResource.isLocked) {
            closePendingPopup(popup);
            showSnackbar(t('lock.locked'), 'error');
            onClose();
            return;
        }

        const editUrl = isIntellect
            ? await getIntellectUrl(previewResource, user)
            : await getOfficeEditUrl(previewResource, user);

        if (!editUrl) {
            closePendingPopup(popup);
            showSnackbar(t('user.filePreview.toast.openDocumentFail'), 'error');
            return;
        }

        openDocumentWindow(editUrl, popup);

        // 상세 응답에는 sharedByUserSeq 가 없어 원래도 userSeq 였다
        const registered = await registerRecent(
            previewResource.resourceSeq,
            previewResource.userSeq ?? undefined
        );
        if (!registered) {
            showSnackbar(t('recent.register.fail'), 'error');
        }
        showSnackbar(t('user.filePreview.toast.openDocumentSuccess'), 'success');

        onClose();
    };

    const canEdit =
        !isFolder &&
        item?.canEdit &&
        (!isNotOffice || !isNotIntellect) &&
        !device.isPhone &&
        !(isIntellect && isLocked) &&
        !(isIntellect && !intellectEnabled);

    // 메뉴 위치 보정
    useLayoutEffect(() => {
        if (!menuRef.current) return;

        const { offsetHeight, offsetWidth } = menuRef.current;
        const { innerHeight, innerWidth } = window;

        let top = menuState.top;
        let left = menuState.left;

        const target = window.event?.target;
        if (target instanceof Element && target.id === 'dots') {
            top = target.getBoundingClientRect().bottom + 12;
        } else if (target instanceof Element && target.id === 'dots-button') {
            top = target.getBoundingClientRect().bottom + 6;
        }

        if (top + offsetHeight > innerHeight) top = innerHeight - offsetHeight - 10;
        if (left + offsetWidth > innerWidth) left = innerWidth - offsetWidth - 100;

        setPosition({ top, left });
    }, [menuState.top, menuState.left, menuState.visible]);

    useEffect(() => {
        const handleClickOutside = (e: Event) => {
            const inside = e.target instanceof Node && menuRef.current?.contains(e.target);
            if (menuRef.current && !inside) onClose();
        };
        if (menuState.visible) {
            document.addEventListener('mousedown', handleClickOutside);
            document.addEventListener('touchstart', handleClickOutside);
        }
        return () => {
            document.removeEventListener('mousedown', handleClickOutside);
            document.removeEventListener('touchstart', handleClickOutside);
        };
    }, [menuState.visible, onClose]);

    if (!menuState.visible || !item) return null;

    return (
        <ul ref={menuRef} style={{ ...menuStyles, top: position.top, left: position.left }}>
            {items.length === 1 && (
                <CustomMenuItem
                    text={t('common.action.previewOpen')}
                    keyText={`${formatShortcut('Enter')}`}
                    onClick={handlePreview}
                    disabled={!item?.canView}
                />
            )}
            {canEdit && <CustomMenuItem text={t('common.action.edit')} onClick={handleEdit} />}
            <CustomMenuItem
                text={t('common.action.download')}
                onClick={() => handleDownload(items)}
                disabled={!item?.canDownload}
            />
        </ul>
    );
}
