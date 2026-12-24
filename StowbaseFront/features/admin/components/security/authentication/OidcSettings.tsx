import {
    IconButton,
    Radio,
    Table,
    TableBody,
    TableCell,
    TableHead,
    TableRow,
    Typography,
} from '@mui/material';
import Box from '@mui/material/Box';
import { styled } from '@mui/material/styles';
import palette from '@/shared/theme/palette';
import { useState } from 'react';
import type { Dispatch, SetStateAction } from 'react';
import { useTranslations } from 'use-intl';
import { useDialog } from '@/shared/provider/DialogProvider';
import OidcIdpContextMenu from '@/shared/components/login-settings/OidcIdpContextMenu';
import AddIdpDialog from '@/shared/components/login-settings/AddIdpDialog';
import AddIcon from '@mui/icons-material/Add';
import MoreHorizIcon from '@mui/icons-material/MoreHoriz';
import ContentCopyIcon from '@mui/icons-material/ContentCopy';
import dayjs from 'dayjs';
import { copyTextToClipboard } from '@/shared/utils/clipboard';
import { useSnackbarContext } from '@/shared/provider/SnackbarProvider';
import type { OidcProviderItem } from '@/shared/components/login-settings/oidcProvider';

const STATUS_BADGE = {
    connected: {
        background: '#EDFAF4',
        outline: '1px #C8F0E0 solid',
        color: '#10A870',
    },
    disconnected: {
        background: '#EFF1F5',
        outline: '1px #E2E5EC solid',
        color: '#727B8C',
    },
};

const TableRoot = styled('div')(() => ({
    width: '100%',
    overflowX: 'auto',

    '& table': {
        width: '100%',
        boxShadow: 'none',
        minWidth: 580,
    },

    '& th': {
        height: 36,
        padding: '0 !important',
        backgroundColor: 'transparent !important',
        borderBottom: 'none !important',
        borderTop: 'none !important',
        verticalAlign: 'top',
        overflow: 'hidden',
    },

    '& td': {
        height: 44,
        padding: '0px 32px 0px 8px',
        background: palette.white,
        borderBottom: `1px ${palette.table_divider_nomal} solid`,
    },

    '& td:first-child': {
        padding: '0 20px',
    },

    '& td:last-child': {
        paddingLeft: 0,
        paddingRight: '8px',
    },
}));

const thInnerSx = {
    height: 30,
    px: '8px',
    display: 'flex',
    alignItems: 'center',
    backgroundColor: palette.white,
    boxShadow: `0px 1px 6px ${palette.control_border_normal}`,
    borderTop: `1px ${palette.divider_8} solid`,
};

type OidcSettingsProps = {
    oidcProviders: OidcProviderItem[];
    setOidcProviders: Dispatch<SetStateAction<OidcProviderItem[]>>;
    /** IdP 에 등록할 redirect_uri */
    callbackUrl: string;
};

export default function OidcSettings({
    oidcProviders,
    setOidcProviders,
    callbackUrl,
}: OidcSettingsProps) {
    const t = useTranslations();
    const { openDialog } = useDialog();
    const { showSnackbar } = useSnackbarContext();

    // IdP 쪽에 등록해야 하는 redirect_uri — 관리자가 직접 조합하지 않도록 보여 주고 복사하게 한다
    const handleCopyCallbackUrl = async () => {
        const success = await copyTextToClipboard(
            callbackUrl,
            t('shareClipboardPrompt.description')
        );
        showSnackbar(
            t(success ? 'admin.loginSetting.oidcConfig.callbackUrlCopied' : 'clipboard.copyFail'),
            success ? 'success' : 'error'
        );
    };

    const [menuAnchor, setMenuAnchor] = useState<HTMLElement | null>(null);
    const [menuTargetSeq, setMenuTargetSeq] = useState<OidcProviderItem['ssoProviderSeq']>(null);
    const [addIdpOpen, setAddIdpOpen] = useState(false);

    const displayProviders = oidcProviders;

    const handleActivateOidcProvider = (ssoProviderSeq: OidcProviderItem['ssoProviderSeq']) => {
        openDialog('alert', {
            title: t('admin.loginSetting.changeIdpDialog.title'),
            description: t('admin.loginSetting.changeIdpDialog.desc'),
            buttonName: t('common.button.change'),
            maxWidth: 360,
            onClick: () => {
                setOidcProviders(prev =>
                    prev.map(p => ({
                        ...p,
                        status: p.ssoProviderSeq === ssoProviderSeq ? 'ACTIVE' : 'INACTIVE',
                    }))
                );
            },
        });
    };

    return (
        <Box
            sx={{
                width: '100%',
                borderRadius: '6px',
                outline: `1px ${palette.divider_8} solid`,
                outlineOffset: '-1px',
                overflow: 'hidden',
            }}
        >
            {/* 헤더 */}
            <Box
                sx={{
                    py: '16px',
                    pl: '20px',
                    pr: '16px',
                    background: palette.bg_gray,
                    display: 'flex',
                    alignItems: 'center',
                    gap: '8px',
                }}
            >
                <Box sx={{ flex: 1, display: 'flex', flexDirection: 'column', gap: '4px' }}>
                    <Typography sx={{ typography: 'subtitle1', color: palette.text_100 }}>
                        {t('admin.loginSetting.oidcConfig.title')}
                    </Typography>
                    <Typography sx={{ typography: 'body7', color: palette.text_60 }}>
                        {t('admin.loginSetting.oidcConfig.desc')}
                    </Typography>
                </Box>
                <Box
                    onClick={() => setAddIdpOpen(true)}
                    sx={{
                        height: '28px',
                        pl: '6px',
                        pr: '8px',
                        background: palette.white,
                        borderRadius: '4px',
                        outline: `1px ${palette.control_border_normal} solid`,
                        outlineOffset: '-1px',
                        display: 'flex',
                        alignItems: 'center',
                        gap: '4px',
                        cursor: 'pointer',
                        flexShrink: 0,
                    }}
                >
                    <AddIcon sx={{ fontSize: '20px', color: palette.text_80, opacity: 0.8 }} />
                    <Typography
                        sx={{
                            fontSize: '12px',
                            fontWeight: 500,
                            lineHeight: '16px',
                            color: palette.text_80,
                        }}
                    >
                        {t('admin.loginSetting.oidcConfig.addIdpBtn')}
                    </Typography>
                </Box>
            </Box>

            {/* IdP 에 등록할 Redirect URI */}
            {callbackUrl && (
                <Box
                    sx={{
                        px: '20px',
                        py: '12px',
                        background: palette.white,
                        borderBottom: `1px ${palette.divider_8} solid`,
                        display: 'flex',
                        flexDirection: 'column',
                        gap: '6px',
                    }}
                >
                    <Typography sx={{ typography: 'subtitle2', color: palette.text_100 }}>
                        {t('admin.loginSetting.oidcConfig.callbackUrlLabel')}
                    </Typography>
                    <Typography sx={{ typography: 'body7', color: palette.text_60 }}>
                        {t('admin.loginSetting.oidcConfig.callbackUrlDesc')}
                    </Typography>
                    <Box
                        sx={{
                            display: 'flex',
                            alignItems: 'center',
                            gap: '4px',
                            minWidth: 0,
                            pl: '10px',
                            pr: '4px',
                            height: '32px',
                            borderRadius: '4px',
                            background: palette.bg_gray,
                            outline: `1px ${palette.control_border_normal} solid`,
                            outlineOffset: '-1px',
                        }}
                    >
                        <Typography
                            data-testid="oidc-callback-url"
                            sx={{
                                flex: 1,
                                minWidth: 0,
                                fontFamily: 'monospace',
                                fontSize: '13px',
                                color: palette.text_80,
                                overflow: 'hidden',
                                textOverflow: 'ellipsis',
                                whiteSpace: 'nowrap',
                            }}
                            title={callbackUrl}
                        >
                            {callbackUrl}
                        </Typography>
                        <IconButton
                            size="small"
                            onClick={handleCopyCallbackUrl}
                            aria-label={t('admin.loginSetting.oidcConfig.callbackUrlCopy')}
                            title={t('admin.loginSetting.oidcConfig.callbackUrlCopy')}
                        >
                            <ContentCopyIcon sx={{ fontSize: '16px', color: palette.text_60 }} />
                        </IconButton>
                    </Box>
                </Box>
            )}

            {/* 테이블 */}
            <TableRoot>
                <Table>
                    <TableHead>
                        <TableRow>
                            <TableCell sx={{ width: 64 }}>
                                <Box sx={{ ...thInnerSx, justifyContent: 'center' }}>
                                    <Typography
                                        sx={{ typography: 'body9', color: palette.text_60 }}
                                    >
                                        {t('admin.loginSetting.oidcConfig.table.connectionSetting')}
                                    </Typography>
                                </Box>
                            </TableCell>
                            <TableCell sx={{ width: { xs: '40%', md: 320 } }}>
                                <Box sx={thInnerSx}>
                                    <Typography
                                        sx={{ typography: 'body9', color: palette.text_60 }}
                                    >
                                        {t('admin.loginSetting.oidcConfig.table.name')}
                                    </Typography>
                                </Box>
                            </TableCell>
                            <TableCell sx={{ width: 160 }}>
                                <Box sx={thInnerSx}>
                                    <Typography
                                        sx={{ typography: 'body9', color: palette.text_60 }}
                                    >
                                        {t('admin.loginSetting.oidcConfig.table.registeredAt')}
                                    </Typography>
                                </Box>
                            </TableCell>
                            <TableCell sx={{ width: 88 }}>
                                <Box sx={thInnerSx}>
                                    <Typography
                                        sx={{ typography: 'body9', color: palette.text_60 }}
                                    >
                                        {t('admin.loginSetting.oidcConfig.table.connectionStatus')}
                                    </Typography>
                                </Box>
                            </TableCell>
                            <TableCell>
                                <Box sx={thInnerSx} />
                            </TableCell>
                        </TableRow>
                    </TableHead>
                    <TableBody>
                        {oidcProviders?.length === 0 && (
                            <TableRow>
                                <TableCell colSpan={5} sx={{ borderBottom: 'none', p: 0 }}>
                                    <Box
                                        sx={{
                                            height: 160,
                                            display: 'flex',
                                            alignItems: 'center',
                                            justifyContent: 'center',
                                        }}
                                    >
                                        <Typography
                                            sx={{ typography: 'body7', color: palette.text_40 }}
                                        >
                                            {t('admin.loginSetting.oidcConfig.table.empty')}
                                        </Typography>
                                    </Box>
                                </TableCell>
                            </TableRow>
                        )}
                        {oidcProviders?.length > 0 &&
                            displayProviders.map(provider => {
                                const isConnected = provider.status === 'ACTIVE';
                                const badge = isConnected
                                    ? STATUS_BADGE.connected
                                    : STATUS_BADGE.disconnected;
                                return (
                                    <TableRow key={provider.ssoProviderSeq}>
                                        {/* 기본: 양쪽 padding 20px, 중앙 정렬 */}
                                        <TableCell align="center">
                                            <Radio
                                                checked={provider.status === 'ACTIVE'}
                                                onChange={() => {
                                                    if (provider.status !== 'ACTIVE') {
                                                        handleActivateOidcProvider(
                                                            provider.ssoProviderSeq
                                                        );
                                                    }
                                                }}
                                                size="small"
                                                sx={{
                                                    p: 0,
                                                    color: palette.control_border_normal,
                                                    '&.Mui-checked': { color: palette.text_80 },
                                                }}
                                            />
                                        </TableCell>
                                        <TableCell>
                                            <Typography
                                                noWrap
                                                sx={{ typography: 'body7', color: palette.text_80 }}
                                            >
                                                {provider.displayName}
                                            </Typography>
                                        </TableCell>
                                        <TableCell>
                                            <Typography
                                                sx={{ typography: 'body9', color: palette.text_60 }}
                                            >
                                                {provider.registerDate
                                                    ? dayjs(provider.registerDate).format(
                                                          'YYYY. M. D. HH:mm'
                                                      )
                                                    : '-'}
                                            </Typography>
                                        </TableCell>
                                        <TableCell>
                                            <Box
                                                sx={{
                                                    px: '8px',
                                                    py: '2px',
                                                    background: badge.background,
                                                    borderRadius: '100px',
                                                    outline: badge.outline,
                                                    outlineOffset: '-1px',
                                                    display: 'inline-flex',
                                                    alignItems: 'center',
                                                }}
                                            >
                                                <Typography
                                                    sx={{
                                                        fontSize: '12px',
                                                        fontWeight: 500,
                                                        lineHeight: '16px',
                                                        color: badge.color,
                                                    }}
                                                >
                                                    {isConnected
                                                        ? t(
                                                              'admin.loginSetting.oidcConfig.table.connected'
                                                          )
                                                        : t(
                                                              'admin.loginSetting.oidcConfig.table.disconnected'
                                                          )}
                                                </Typography>
                                            </Box>
                                        </TableCell>
                                        {/* 액션: 오른쪽 정렬, pr 8px */}
                                        <TableCell align="right">
                                            <IconButton
                                                size="small"
                                                sx={{ p: '6px', borderRadius: '32px' }}
                                                onClick={e => {
                                                    setMenuAnchor(e.currentTarget);
                                                    setMenuTargetSeq(provider.ssoProviderSeq);
                                                }}
                                            >
                                                <MoreHorizIcon
                                                    sx={{
                                                        fontSize: '20px',
                                                        color: palette.text_80,
                                                        opacity: 0.8,
                                                    }}
                                                />
                                            </IconButton>
                                        </TableCell>
                                    </TableRow>
                                );
                            })}
                    </TableBody>
                </Table>
            </TableRoot>

            <OidcIdpContextMenu
                anchorEl={menuAnchor}
                onClose={() => setMenuAnchor(null)}
                provider={oidcProviders.find(p => p.ssoProviderSeq === menuTargetSeq) ?? null}
                onEditSuccess={updatedProvider =>
                    setOidcProviders(prev =>
                        prev.map(p =>
                            p.ssoProviderSeq === updatedProvider.ssoProviderSeq
                                ? updatedProvider
                                : p
                        )
                    )
                }
                onDeleteSuccess={ssoProviderSeq =>
                    setOidcProviders(prev => prev.filter(p => p.ssoProviderSeq !== ssoProviderSeq))
                }
            />

            <AddIdpDialog
                open={addIdpOpen}
                onClose={() => setAddIdpOpen(false)}
                onSuccess={newProvider =>
                    setOidcProviders(prev => [
                        newProvider,
                        ...prev.map((p): OidcProviderItem => ({ ...p, status: 'INACTIVE' })),
                    ])
                }
            />
        </Box>
    );
}
