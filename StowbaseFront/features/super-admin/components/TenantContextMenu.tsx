import { useEffect, useLayoutEffect, useRef, useState } from 'react';
import type { CSSProperties } from 'react';
import { MenuItem, Stack, Typography } from '@mui/material';
import type { MenuItemProps } from '@mui/material';
import { useTranslations } from 'use-intl';
import { useDialog } from '@/shared/provider/DialogProvider';
import { useSnackbarContext } from '@/shared/provider/SnackbarProvider';
import palette from '@/shared/theme/palette';
import api from '@/shared/utils/api';
import { isApiError, isAxiosResponse } from '@/shared/utils/apiResponse';
import type { Schemas } from '@/types/api';

const menuStyles: CSSProperties = {
    position: 'fixed',
    zIndex: 1202,
    minWidth: 77,
    borderRadius: '6px',
    boxShadow: `0 1px 10px 0 ${palette.divider_12}`,
    border: `1px solid ${palette.control_border_normal}`,
    backgroundColor: palette.btn_white_bg_normal,
    padding: '8px 0',
    listStyle: 'none',
    margin: 0,
};

type CustomMenuItemProps = Omit<MenuItemProps, 'children'> & { text: string };

function CustomMenuItem({ text, ...props }: CustomMenuItemProps) {
    return (
        <MenuItem {...props} sx={{ width: '100%', px: 3 }}>
            <Stack
                direction="row"
                sx={{ width: '100%' }}
                alignItems="center"
                justifyContent="center"
            >
                <Typography variant="body5" color="text_80">
                    {text}
                </Typography>
            </Stack>
        </MenuItem>
    );
}

/** 테넌트 목록 행 — 메뉴는 열린 행 하나를 받는다 */
export type TenantRow = Schemas['SuperAdminTenantListResponse'];

export type TenantContextMenuState = { visible: boolean; top: number; left: number };

export type TenantContextMenuProps = {
    menuState: TenantContextMenuState;
    onClose: () => void;
    reload?: () => unknown;
    /** 수정 다이얼로그가 목록 한 행만 고칠 때 쓴다(UpdateTenantDialog 로 그대로 넘긴다) */
    listPatch?: unknown;
    item: TenantRow | null | undefined;
};

/** 클릭한 요소 — 점 세 개 버튼이면 메뉴를 버튼 바로 아래에 붙인다 */
const eventTargetElement = (): Element | null => {
    const target = window.event?.target;
    return target instanceof Element ? target : null;
};

export default function TenantContextMenu({
    menuState,
    onClose,
    reload,
    item,
    listPatch,
}: TenantContextMenuProps) {
    const menuRef = useRef<HTMLUListElement>(null);
    const t = useTranslations();
    const { openDialog } = useDialog();
    const { showSnackbar } = useSnackbarContext();
    const [position, setPosition] = useState({ top: menuState.top, left: menuState.left });

    useLayoutEffect(() => {
        if (!menuRef.current) return;

        const { offsetHeight, offsetWidth } = menuRef.current;
        let top = menuState.top;
        let left = menuState.left;

        const target = eventTargetElement();
        if (target?.id === 'dots') {
            top = target.getBoundingClientRect().bottom + 12;
        } else if (target?.id === 'dots-button') {
            top = target.getBoundingClientRect().bottom + 6;
        }

        if (top + offsetHeight > window.innerHeight) top = window.innerHeight - offsetHeight - 10;
        if (left + offsetWidth > window.innerWidth) left = window.innerWidth - offsetWidth - 100;

        setPosition({ top, left });
    }, [menuState.top, menuState.left, menuState.visible]);

    useEffect(() => {
        const handleClickOutside = (e: MouseEvent | TouchEvent) => {
            if (!(e.target instanceof Node)) return;
            if (menuRef.current && !menuRef.current.contains(e.target)) onClose();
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

    const handleEdit = () => {
        openDialog('editTenant', { tenantSeq: item.tenantSeq, reload, listPatch });
        onClose();
    };

    // 라이선스가 있으면 갱신(새 파일로 교체), 없으면 등록 — 같은 API, 문구와 현재 라이선스 표시만 다르다
    const licenseRegistered = !!item.license;
    const handleLicense = () => {
        openDialog('tenantLicense', { item, reload, registered: licenseRegistered });
        onClose();
    };

    // 테넌트당 하나 — 연결돼 있으면 수정, 아니면 등록(같은 다이얼로그, 수정이면 현재 값을 채운다)
    const officeRegistered = item.office?.connectionType === 'onPremise';
    const handleOffice = () => {
        openDialog('tenantOffice', { item, reload, registered: officeRegistered });
        onClose();
    };

    // 테넌트 삭제는 SYSTEM_MANAGED 만(서버도 SELF_MANAGED 는 TENANT_010) — 되돌릴 수 없어 확인을 받는다
    const handleDelete = () => {
        const tenantSeq = item.tenantSeq;
        openDialog('alert', {
            title: t('superAdmin.tenantDeleteDialog.title'),
            description: t('superAdmin.tenantDeleteDialog.desc', {
                tenantName: item.tenantName ?? '',
            }),
            buttonName: t('common.action.delete'),
            onClick: async () => {
                const res = await api.Delete(`super-admin/tenants/${tenantSeq}`);
                // 이미 지워진 테넌트(404)도 목록에서 빠지면 되므로 성공으로 본다
                // 실패면 api 헬퍼가 응답 본문({ code, errorCode })을 돌려준다
                if (
                    (isAxiosResponse(res) && res.status === 200) ||
                    (isApiError(res) && res.code === 404)
                ) {
                    showSnackbar(t('superAdmin.tenantDeleteDialog.success'), 'success');
                    await reload?.();
                } else {
                    showSnackbar(t('superAdmin.tenantDeleteDialog.fail'), 'error');
                }
            },
        });
        onClose();
    };

    return (
        <ul ref={menuRef} style={{ ...menuStyles, top: position.top, left: position.left }}>
            <CustomMenuItem text={t('common.action.modify')} onClick={handleEdit} />
            <CustomMenuItem
                text={t(
                    licenseRegistered
                        ? 'superAdmin.tenantMenu.licenseRenew'
                        : 'superAdmin.tenantMenu.license'
                )}
                onClick={handleLicense}
            />
            <CustomMenuItem
                text={t(
                    officeRegistered
                        ? 'superAdmin.tenantMenu.officeModify'
                        : 'superAdmin.tenantMenu.officeRegister'
                )}
                onClick={handleOffice}
            />
            {item.tenantType === 'SYSTEM_MANAGED' && (
                <CustomMenuItem text={t('common.action.delete')} onClick={handleDelete} />
            )}
        </ul>
    );
}
