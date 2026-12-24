import { useEffect, useRef, useState, useLayoutEffect } from 'react';
import type { CSSProperties } from 'react';
import {
    Divider,
    ListItemButton,
    ListItemIcon,
    ListItemText,
    Stack,
    Typography,
} from '@mui/material';
import { useTranslations } from 'use-intl';
import { useDialog } from '@/shared/provider/DialogProvider';
import palette from '@/shared/theme/palette';
import { useRouter } from '@/shared/hooks/useRouter';
import { getResourceDetail } from '@/features/drive/apis/resourceApi';
import { useUser } from '@/shared/context/UserContext';
import { useSnackbarContext } from '@/shared/provider/SnackbarProvider';
import { getFile } from '@/shared/constants/FILES';
import Image from '@/shared/components/Image';
import { createDocument, getOfficeEditUrl } from '@/features/drive/apis/webOfficeApi';
import { registerRecent } from '@/features/drive/apis/recentApi';
import checkDevice from '@/shared/utils/etc';
import { getIntellectUrl } from '@/features/drive/apis/intellectApi';
import {
    closePendingPopup,
    openDocumentWindow,
    openPendingPopup,
} from '@/features/drive/utils/documentWindow';
import useClientConfig from '@/shared/hooks/useClientConfig';
import useOfficeFeature from '@/features/drive/hooks/useOfficeFeature';
import type { OfficeCreateType } from '@/features/drive/hooks/useOfficeFeature';
import type { UploadNode } from '@/features/drive/components/dialog/UploadDialog';
import type { Schemas } from '@/types/api';
import { isApiError } from '@/shared/utils/apiResponse';
import type { OfficeItem } from '@/features/drive/apis/webOfficeApi';

type FolderNode = Extract<UploadNode, { type: 'folder' }>;

/** 메뉴 종류 → 문서 템플릿(tt). 서버는 대소문자를 가리지 않아(DocumentTemplateType.from) 원래 소문자도 받았다 */
const TEMPLATE_TYPE: Record<OfficeCreateType | 'note', Schemas['DocumentCreateRequest']['tt']> = {
    word: 'WORD',
    excel: 'EXCEL',
    ppt: 'PPT',
    note: 'NOTE',
};

/** 빈 공간 우클릭 메뉴 위치 */
export type DriveContextMenuState = { visible: boolean; top: number; left: number };

type StyledDriveContextMenuProps = {
    menuState: DriveContextMenuState;
    onClose: () => void;
    /** 페이지가 넘기지만 쓰지 않는다 — 새로고침은 stowbase_reload 메시지로 한다 */
    reload?: (...args: never[]) => unknown;
};

/** 쿼리의 폴더·드라이브 번호 — 없으면 '', 숫자가 아니면 null(서버가 거절하던 값) */
const querySeq = (value: string | string[] | undefined): number | '' | null => {
    if (!value) return '';
    return typeof value === 'string' && /^\d+$/.test(value) ? Number(value) : null;
};

/** 오피스로 열 수 있게 번호가 있는 상세만 넘긴다(번호 없으면 URL 을 못 만들어 실패 처리) */
const toOfficeItem = (detail: Schemas['ResourceDetailResponse'] | undefined): OfficeItem | null =>
    detail && detail.resourceSeq != null ? { ...detail, resourceSeq: detail.resourceSeq } : null;

/** 폴더 올리기 input 의 디렉터리 선택 속성 — React 타입에 없어 spread 로 넘긴다(DOM 에는 그대로 붙는다) */
const directoryPickerAttributes = { webkitdirectory: '', directory: '' };

const menuStyles: CSSProperties = {
    position: 'fixed',
    zIndex: 1300,
    minWidth: 179,
    borderRadius: '6px',
    boxShadow: `0 1px 10px 0 ${palette.divider_12}`,
    border: `1px solid ${palette.control_border_normal}`,
    backgroundColor: palette.btn_white_bg_normal,
    padding: '8px 0',
    listStyle: 'none',
    margin: 0,
};

const StyledDriveContextMenu = ({ menuState, onClose }: StyledDriveContextMenuProps) => {
    const menuRef = useRef<HTMLUListElement>(null);
    const t = useTranslations();
    const { openDialog } = useDialog();
    const { showSnackbar } = useSnackbarContext();
    const { intellectEnabled } = useClientConfig();
    const officeFeature = useOfficeFeature();

    const [position, setPosition] = useState({ top: menuState.top, left: menuState.left });
    const fileInputRef = useRef<HTMLInputElement>(null);
    const folderInputRef = useRef<HTMLInputElement>(null);

    const device = checkDevice();
    const isPhone = device?.isPhone;
    const isTablet = device?.isTablet;

    const router = useRouter();
    const user = useUser();

    const createNewDocument = async (type: OfficeCreateType | 'note') => {
        const isNote = type === 'note';
        const popup = openPendingPopup();

        try {
            const pfs = router.query.pfs || '';
            const ss = router.query.ss || '';
            const root = router.asPath.replace(/^\//, '').split(/[/?#]/)[0];

            // 쿼리 값은 문자열이라 번호로 바꿔 보낸다. 숫자가 아니면 서버가 거절하던 것처럼 실패로 처리한다
            const pfsSeq = querySeq(router.query.pfs);
            const ssSeq = querySeq(router.query.ss);
            if (pfsSeq === null || ssSeq === null) {
                closePendingPopup(popup);
                showSnackbar(t('newOfficeCreate.fail'), 'error');
                return;
            }

            const res = await createDocument(
                TEMPLATE_TYPE[type],
                user,
                pfsSeq,
                ssSeq ? ssSeq : user?.userSeq
            );
            if (isApiError(res) || res?.code !== 201) {
                closePendingPopup(popup);
                showSnackbar(t('newOfficeCreate.fail'), 'error');
                return;
            }

            const documentResourceSeq = res.data?.resourceSeq;
            // 만든 문서 번호가 없으면 열 수 없다 — 아래에서 URL 을 못 만들어 실패하던 경로와 같다
            if (documentResourceSeq == null) throw new Error('Document not created');
            // 생성 응답에는 sharedByUserSeq 가 없어 원래도 userSeq 였다
            const documentSs = res.data?.userSeq ?? undefined;
            const newDocument = await getResourceDetail(documentResourceSeq, { ss: documentSs });

            const editUrl = isNote
                ? await getIntellectUrl(newDocument, user)
                : await getOfficeEditUrl(toOfficeItem(newDocument), user);
            if (!editUrl) throw new Error('Edit URL not generated');

            openDocumentWindow(editUrl, popup);

            const registered = await registerRecent(documentResourceSeq, documentSs);
            if (!registered) {
                showSnackbar(t('recent.register.fail'), 'error');
            }
            const query = pfs ? `?pfs=${pfs}&ss=${ss}` : ``;
            router.push(`/${root}${query}`);
            window.postMessage('stowbase_reload', '*');
            window.postMessage('quota_reload', '*');
            showSnackbar(
                t(isNote ? 'newIntellectCreate.success' : 'newOfficeCreate.success'),
                'success'
            );
        } catch {
            closePendingPopup(popup);
            showSnackbar(t(isNote ? 'common.toast.fail' : 'newOfficeCreate.fail'), 'error');
            return;
        }
    };

    // 메뉴 위치 보정
    useLayoutEffect(() => {
        if (!menuRef.current) return;

        const { offsetHeight, offsetWidth } = menuRef.current;
        const { innerHeight, innerWidth } = window;

        let top = menuState.top;
        let left = menuState.left;

        if (top + offsetHeight > innerHeight) {
            top = innerHeight - offsetHeight - 10; // 아래 벗어남 → 위로 띄움
        }

        if (left + offsetWidth > innerWidth) {
            left = innerWidth - offsetWidth - 10; // 오른쪽 벗어남 → 왼쪽으로
        }

        setPosition({ top, left });
    }, [menuState.top, menuState.left, menuState.visible]);

    useEffect(() => {
        const handleClickOutside = (event: MouseEvent | TouchEvent) => {
            const inside = event.target instanceof Node && menuRef.current?.contains(event.target);
            if (menuRef.current && !inside) {
                onClose();
            }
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

    if (!menuState.visible) {
        return null;
    }

    return (
        <ul
            ref={menuRef}
            style={{
                ...menuStyles,
                top: position.top,
                left: position.left,
            }}
        >
            <ListItemButton
                sx={{
                    px: 6,
                    gap: 2,
                }}
                onClick={() => {
                    openDialog('folderCreate', {
                        pfs: router.query.pfs || '',
                        ss: router.query.ss || '',
                    });
                }}
            >
                <ListItemIcon sx={{ minWidth: 28 }}>
                    <Image
                        src={getFile('folder')?.src ?? ''}
                        alt={'folder'}
                        width={24}
                        height={24}
                    />
                </ListItemIcon>
                <ListItemText
                    primary={t('uploadDialog.newFolder')}
                    sx={{ color: palette.text_80 }}
                />
            </ListItemButton>
            <Divider sx={{ my: 1, borderColor: palette.divider_8, borderBottomWidth: 0.5 }} />
            {officeFeature.createMenus.map(menu => (
                <ListItemButton
                    key={menu.type}
                    sx={{ px: 6, gap: 2 }}
                    onClick={async () => {
                        onClose();
                        await createNewDocument(menu.type);
                    }}
                >
                    <ListItemIcon sx={{ minWidth: 28 }}>
                        <Image
                            src={getFile(menu.icon)?.src ?? ''}
                            alt={menu.type}
                            width={24}
                            height={24}
                        />
                    </ListItemIcon>
                    <ListItemText primary={t(menu.label)} sx={{ color: palette.text_80 }} />
                </ListItemButton>
            ))}
            {intellectEnabled && (
                <ListItemButton
                    sx={{
                        px: 6,
                        gap: 2,
                    }}
                    onClick={async () => {
                        onClose();
                        await createNewDocument('note');
                    }}
                >
                    <ListItemIcon sx={{ minWidth: 28 }}>
                        <Image
                            src={getFile('intellect')?.src ?? ''}
                            alt={'folder'}
                            width={24}
                            height={24}
                        />
                    </ListItemIcon>
                    <ListItemText
                        primary={
                            <Stack direction="row" alignItems="center" gap={1}>
                                {/* 원래 variant 에 typography.body8 객체를 넘겨 테마 variant 가 적용되지 않았다 — 같은 모양(글꼴 상속·span) */}
                                <Typography
                                    variant="inherit"
                                    component="span"
                                    color={palette.text_80}
                                >
                                    {t('uploadDialog.newIntellect')}
                                </Typography>
                                <Typography
                                    variant="caption"
                                    sx={{
                                        color: palette.text_80,
                                        position: 'relative',
                                        top: '0px',
                                    }}
                                >
                                    {t('label.beta')}
                                </Typography>
                            </Stack>
                        }
                    />
                </ListItemButton>
            )}
            {(officeFeature.canCreate || intellectEnabled) && (
                <Divider sx={{ my: 1, borderColor: palette.divider_8, borderBottomWidth: 0.5 }} />
            )}
            <ListItemButton
                sx={{ px: 6, gap: 2 }}
                onClick={() => {
                    fileInputRef.current?.click();
                }}
            >
                <input
                    type="file"
                    ref={fileInputRef}
                    style={{ display: 'none' }}
                    multiple
                    onChange={e => {
                        const files = Array.from(e.target.files ?? []);
                        if (files.length === 0) return;

                        const uploadItems: UploadNode[] = files.map(file => ({
                            name: file.name,
                            type: 'file' as const,
                            file: file,
                        }));

                        openDialog('uploadFiles', {
                            uploadItems: uploadItems,
                            reload: () => window.postMessage('stowbase_reload', '*'),
                        });

                        e.target.value = '';
                        onClose();
                    }}
                />
                <ListItemIcon sx={{ minWidth: 28 }}>
                    {/*<Image src={getFile('xlsx').src} alt={"folder"} width={24} height={24}/>*/}
                </ListItemIcon>
                <ListItemText
                    primary={t('uploadDialog.fileUpload')}
                    sx={{ color: palette.text_80 }}
                />
            </ListItemButton>
            {!isPhone && !isTablet && (
                <ListItemButton
                    sx={{ px: 6, gap: 2 }}
                    onClick={() => {
                        folderInputRef.current?.click();
                    }}
                >
                    <ListItemIcon sx={{ minWidth: 28 }}>
                        {/*<Image src={getFile('xlsx').src} alt={"folder"} width={24} height={24}/>*/}
                    </ListItemIcon>
                    <ListItemText
                        primary={t('uploadDialog.folderUpload')}
                        sx={{ color: palette.text_80 }}
                    />
                </ListItemButton>
            )}
            <input
                type="file"
                ref={folderInputRef}
                style={{ display: 'none' }}
                multiple
                onChange={e => {
                    const files = Array.from(e.target.files ?? []);
                    if (files.length === 0) return;

                    const rootNodes: UploadNode[] = [];

                    files.forEach(file => {
                        const path = file.webkitRelativePath || file.name;
                        const parts = path.split('/').filter(p => p);

                        const fileName = parts[parts.length - 1];
                        const folderParts = parts.slice(0, -1);

                        let currentChildren: UploadNode[] = rootNodes;

                        folderParts.forEach(part => {
                            let folderNode = currentChildren.find(
                                (child): child is FolderNode =>
                                    child.name === part && child.type === 'folder'
                            );

                            if (!folderNode) {
                                folderNode = {
                                    name: part,
                                    type: 'folder',
                                    children: [],
                                    file: null,
                                };
                                currentChildren.push(folderNode);
                            }
                            // 여기서 만든 폴더 노드는 늘 children 이 있다
                            folderNode.children ??= [];
                            currentChildren = folderNode.children;
                        });

                        if (fileName) {
                            currentChildren.push({
                                name: fileName,
                                type: 'file',
                                file: file,
                            });
                        }
                    });

                    openDialog('uploadFiles', {
                        uploadItems: rootNodes,
                        reload: () => window.postMessage('stowbase_reload', '*'),
                    });

                    e.target.value = '';
                    onClose();
                }}
                {...directoryPickerAttributes}
            />
        </ul>
    );
};
export default StyledDriveContextMenu;
