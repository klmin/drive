import { useState } from 'react';
import { Menu, MenuItem, Typography } from '@mui/material';
import { useTranslations } from 'use-intl';
import palette from '@/shared/theme/palette';
import { useDialog } from '@/shared/provider/DialogProvider';
import UpdateIdpDialog from '@/shared/components/login-settings/UpdateIdpDialog';
import type { OidcProviderItem } from '@/shared/components/login-settings/oidcProvider';

type OidcProvider = OidcProviderItem;

type OidcIdpContextMenuProps = {
    anchorEl: HTMLElement | null;
    onClose: () => void;
    /** 메뉴를 연 IdP — 목록에서 찾지 못하면 null */
    provider: OidcProvider | null;
    onEditSuccess?: (provider: OidcProvider) => void;
    /** 저장 전에 붙인 IdP 는 번호가 없어 null 이다 */
    onDeleteSuccess?: (ssoProviderSeq: OidcProvider['ssoProviderSeq']) => void;
};

const menuItemSx = {
    height: '40px',
    pl: '12px',
    pr: '8px',
    gap: '10px',
    justifyContent: 'center',
    backgroundColor: palette.btn_white_bg_normal,
    '&:hover': {
        backgroundColor: palette.btn_white_bg_hover,
    },
};

export default function OidcIdpContextMenu({
    anchorEl,
    onClose,
    provider,
    onEditSuccess,
    onDeleteSuccess,
}: OidcIdpContextMenuProps) {
    const t = useTranslations();
    const { openDialog } = useDialog();
    const [editOpen, setEditOpen] = useState(false);

    const handleEdit = () => {
        onClose();
        setEditOpen(true);
    };

    const handleDelete = () => {
        onClose();
        openDialog('alert', {
            title: t('admin.loginSetting.deleteIdpDialog.title'),
            description: t('admin.loginSetting.deleteIdpDialog.desc'),
            buttonName: t('common.action.delete'),
            maxWidth: 360,
            onClick: () => {
                if (provider) onDeleteSuccess?.(provider.ssoProviderSeq);
            },
        });
    };

    const isActive = provider?.status === 'ACTIVE';

    return (
        <>
            <Menu
                anchorEl={anchorEl}
                open={Boolean(anchorEl)}
                onClose={onClose}
                PaperProps={{
                    sx: {
                        borderRadius: '6px',
                        boxShadow: `0 1px 10px 0 ${palette.divider_12}`,
                        border: `1px solid ${palette.control_border_normal}`,
                        backgroundColor: palette.btn_white_bg_normal,
                        minWidth: 'unset',
                        width: '77px',
                        py: 0,
                    },
                }}
            >
                <MenuItem sx={menuItemSx} onClick={handleEdit}>
                    <Typography variant="body5" color="text_80">
                        {t('common.action.modify')}
                    </Typography>
                </MenuItem>
                <MenuItem sx={menuItemSx} onClick={handleDelete} disabled={isActive}>
                    <Typography variant="body5" color={'text_80'}>
                        {t('common.action.delete')}
                    </Typography>
                </MenuItem>
            </Menu>
            {provider && (
                <UpdateIdpDialog
                    open={editOpen}
                    onClose={() => setEditOpen(false)}
                    provider={provider}
                    onSuccess={onEditSuccess}
                />
            )}
        </>
    );
}
