import { memo, useMemo } from 'react';
import type { Dispatch, SetStateAction } from 'react';
import { Box, Typography, Stack, IconButton } from '@mui/material';
import Image from '@/shared/components/Image';
import dayjs from 'dayjs';
import 'dayjs/locale/ko';
import { useTranslations } from 'use-intl';
import api from '@/shared/utils/api';
import { getResourceDetail } from '@/features/drive/apis/resourceApi';
import StyledSwitchButton from '@/shared/components/button/StyledSwitchButton';
import { getFileByFileType, getItemExt } from '@/shared/constants/FILES';
import palette from '@/shared/theme/palette';
import StyledButton from '@/shared/components/button/StyledButton';
import { useSnackbarContext } from '@/shared/provider/SnackbarProvider';
import { useRouter } from '@/shared/hooks/useRouter';
import { useUser } from '@/shared/context/UserContext';
import { useDialog } from '@/shared/provider/DialogProvider';
import useOfficeViewer from '@/features/drive/hooks/useOfficeViewer';
import { BaseTooltip } from '@/shared/components/tooltip/BaseTooltip';
import EllipsisText from '@/shared/components/tooltip/EllipsisText';
import { formatUnreadCount } from '@/shared/utils/format';
import type { Schemas } from '@/types/api';
import type { Translate } from '@/types/i18n';
import { isAxiosResponse } from '@/shared/utils/apiResponse';

/**
 * 알림 설명 — 서버가 JSON 원문(`@JsonRawValue`)으로 보내 OpenAPI 에는 string 으로 나오지만 실제로는 객체다.
 * 알림 종류마다 채워지는 필드가 다르다.
 */
export type NotificationDescription = {
    tenantSeq?: number | null;
    tenantName?: string | null;
    userName?: string | null;
    fileName?: string | null;
    folderName?: string | null;
    permission?: string | null;
    usagePercentage?: number | string | null;
};

/** 알림 목록 한 건 — description 만 실제 모양(객체)으로 바꾼다 */
export type NotificationRow = Omit<Schemas['NotificationListResponse'], 'description'> & {
    description: NotificationDescription | null;
};

type ShowSnackbar = ReturnType<typeof useSnackbarContext>['showSnackbar'];

const groupNotificationsByDate = (notifications: NotificationRow[], t: Translate) => {
    const grouped: Record<string, NotificationRow[]> = {};
    const today = dayjs();

    notifications.forEach(notification => {
        const itemDate = dayjs(notification.registerDate);
        let dateKey: string;

        if (itemDate.isSame(today, 'day')) {
            dateKey = t('common.dateFilter.today'); // 오늘
        } else if (itemDate.isSame(today.subtract(1, 'day'), 'day')) {
            dateKey = t('common.dateFilter.yesterday'); // 어제
        } else if (today.diff(itemDate, 'day') < 7) {
            dateKey = t('common.dateFilter.last7Days'); // 최근 7일
        } else if (today.diff(itemDate, 'day') < 30) {
            dateKey = t('common.dateFilter.last30Days'); // 최근 30일
        } else if (itemDate.isSame(today, 'year')) {
            dateKey = t('common.dateFilter.thisYear'); // 올해
        } else {
            dateKey = t('data.older');
        }

        if (!grouped[dateKey]) {
            grouped[dateKey] = [];
        }
        grouped[dateKey].push(notification);
    });

    return grouped;
};

type NotificationItemProps = {
    notification: NotificationRow;
    showSnackbar: ShowSnackbar;
    onToggleRead: (notificationSeq: number | null, nextIsRead: boolean) => void;
    onUnreadCountChange?: (count: number) => void;
};

const NotificationItem = memo(
    function NotificationItem({
        notification,
        showSnackbar,
        onToggleRead,
        onUnreadCountChange,
    }: NotificationItemProps) {
        const t = useTranslations();
        const {
            actionType,
            description,
            isRead,
            registerDate,
            resourceSeq,
            resourceName,
            resourceType,
            sharedByUserSeq,
        } = notification;
        const user = useUser();
        const router = useRouter();
        const { openDialog } = useDialog();
        const { isOfficeViewerTarget, openOfficeViewer } = useOfficeViewer();
        const isFile = resourceType === 'FILE';
        const isExternalTenant = description?.tenantSeq !== user?.tenantSeq;
        // 메시지 값 — 다른 테넌트 사용자는 이름 뒤에 테넌트 이름을 붙인다
        const userName = isExternalTenant
            ? `${description?.userName}(${description?.tenantName})`
            : (description?.userName ?? '');
        const fileName = description?.fileName ?? '';

        const checkResourceAccess = async () => {
            const data = await getResourceDetail(resourceSeq, { ss: sharedByUserSeq });

            if (data) {
                return true;
            } else {
                /** 접근 불가
                 *  휴지통에 있는 리소스라면
                    {"status":404,"errorCode":"RESOURCE_005","message":"데이터를 찾을 수 없습니다."}

                    완전 삭제된 리소스라면
                    {"status":403,"errorCode":"PERMISSION_001","message":"리소스가 공유되지 않았습니다."}

                    공유 해제된 리소스라면 (휴지통x, 완전삭제x)
                    {"status":403,"errorCode":"PERMISSION_002","message":"접근 권한이 없습니다"}
                 */
                return false;
            }
        };

        const openShareDisabledResourceDialog = () => {
            openDialog('alert', {
                title: t('admin.share.disabledResourceDialog.title'),
                description: t('admin.share.disabledResourceDialog.desc', {
                    // 접근 불가 리소스는 resourceName이 없으므로 description.fileName으로 대체
                    resourceName: resourceName ? resourceName : fileName,
                }),
                cancelButtonName: '',
                maxWidth: '423PX',
            });
        };

        const handlePreview = async () => {
            if (!(await checkResourceAccess())) {
                openShareDisabledResourceDialog();
                return;
            }

            const item = {
                resourceSeq: resourceSeq,
                resourceName: resourceName,
                sharedByUserSeq: sharedByUserSeq,
                resourceType: resourceType,
            };
            // http TFO 오피스는 다이얼로그 대신 새 창 — 편집 권한 있으면 에디터
            if (isOfficeViewerTarget(item)) {
                openOfficeViewer(item, { preferEdit: true });
                return;
            }
            openDialog('preview', {
                previewItem: item,
                user: user,
                preferEdit: true,
            });
        };

        const handleNavigate = async () => {
            if (!(await checkResourceAccess())) {
                openShareDisabledResourceDialog();
                return;
            }

            const root = sharedByUserSeq === user?.userSeq ? '/drive' : '/shared';
            const query = `pfs=${resourceSeq}&ss=${sharedByUserSeq}`;
            router.push(`${root}?${query}`);
        };

        const renderContent = () => {
            switch (actionType) {
                case 'SHARED':
                case 'UNSHARED':
                    return (
                        <Stack direction={'column'}>
                            <Typography
                                variant="body7"
                                color="text_80"
                                component="div"
                                sx={{
                                    minWidth: 0, // flex 안에서 줄바꿈하려면 필수
                                    wordBreak: 'break-word', // 긴 파일명 줄바꿈
                                    overflowWrap: 'anywhere', // 공백 없는 문자열도 줄바꿈
                                }}
                            >
                                {t.rich(
                                    actionType === 'UNSHARED'
                                        ? 'Notification.UNSHARED'
                                        : 'Notification.SHARED',
                                    {
                                        userName,
                                        fileName,
                                        highlight: chunks => (
                                            <Typography
                                                variant="body6"
                                                component="span"
                                                color={isRead ? 'text_100' : 'text_tab_selected'}
                                                sx={{ display: 'inline' }}
                                            >
                                                {chunks}
                                            </Typography>
                                        ),
                                    }
                                )}
                            </Typography>

                            <StyledButton
                                variant={'outlined'}
                                color={'btn_border'}
                                sx={{
                                    gap: 1.5,
                                    maxWidth: '100%', // 말줄임을 위해
                                    px: 2,
                                    height: { xs: 32, md: 28 },
                                    justifyContent: 'flex-start',
                                    mt: 3,
                                }}
                                onClick={isFile ? handlePreview : handleNavigate}
                            >
                                <Image
                                    src={
                                        getFileByFileType(
                                            getItemExt(notification, description?.fileName),
                                            resourceType
                                        )?.src
                                    }
                                    alt={'file'}
                                    width={16}
                                    height={16}
                                />
                                <Typography
                                    variant={'body9'}
                                    color={'text_80'}
                                    noWrap
                                    sx={{
                                        minWidth: 0, // flex 말줄임
                                        overflow: 'hidden',
                                        textOverflow: 'ellipsis',
                                    }}
                                >
                                    <EllipsisText>{description?.fileName}</EllipsisText>
                                </Typography>
                            </StyledButton>
                        </Stack>
                    );
                case 'STORAGE_WARNING':
                    return (
                        <Typography variant="body7" color={'text_80'} component={'span'}>
                            {t.rich('Notification.STORAGE_WARNING', {
                                usagePercentage: description?.usagePercentage ?? '',
                                highlight: chunks => (
                                    <Typography
                                        variant="body6"
                                        component={'span'}
                                        color={isRead ? 'text_100' : 'text_tab_selected'}
                                    >
                                        {chunks}
                                    </Typography>
                                ),
                            })}
                        </Typography>
                    );

                case 'FILE_UPLOAD':
                    return (
                        <Typography variant="body7" color={'text_80'} component={'span'}>
                            {t.rich('Notification.FILE_UPLOAD', {
                                userName,
                                fileName,
                                folderName: description?.folderName ?? '',
                                highlight: chunks => (
                                    <Typography
                                        variant="body6"
                                        component={'span'}
                                        color={isRead ? 'text_100' : 'text_tab_selected'}
                                    >
                                        {chunks}
                                    </Typography>
                                ),
                            })}
                        </Typography>
                    );

                case 'STORAGE_EXCEEDED':
                    return (
                        <Typography variant="body7" color={'text_80'} component={'span'}>
                            {t.rich('Notification.STORAGE_EXCEEDED', {
                                highlight: chunks => (
                                    <Typography
                                        variant="body6"
                                        component={'span'}
                                        color={isRead ? 'text_100' : 'text_tab_selected'}
                                    >
                                        {chunks}
                                    </Typography>
                                ),
                            })}
                        </Typography>
                    );

                case 'MALWARE_DETECTED':
                case 'PII_EXPOSED':
                    return (
                        <Typography variant="body7" color={'text_80'} component={'span'}>
                            {t.rich(`Notification.${actionType}`, {
                                fileName,
                                highlight: chunks => (
                                    <Typography
                                        variant="body6"
                                        component={'span'}
                                        color={isRead ? 'text_100' : 'text_tab_selected'}
                                    >
                                        {chunks}
                                    </Typography>
                                ),
                            })}
                        </Typography>
                    );

                default:
                    return null;
            }
        };

        const handleRead = async () => {
            const url = notification?.isRead
                ? `notifications/${notification?.notificationSeq}/unread`
                : `notifications/${notification?.notificationSeq}/read`;
            const res = await api.Patch<Schemas['ApiResponseNotificationReadResponse']>(url, {});

            if (isAxiosResponse(res) && res.status === 200) {
                onToggleRead(notification.notificationSeq, !notification.isRead);
                // 응답이 갱신된 전체 안 읽은 수를 돌려준다
                if (typeof res.data?.data?.unreadCount === 'number') {
                    onUnreadCountChange?.(res.data.data.unreadCount);
                }
            } else {
                showSnackbar(t('notifications.updateReadStatus.fail'), 'error');
            }
        };

        return (
            <Stack
                direction={'row'}
                alignItems={'flex-start'}
                gap={4}
                py={{
                    xs: 5,
                    md: 4,
                    borderBottom: `1px solid ${palette.table_divider_nomal}`,
                }}
            >
                <Box
                    alignItems={'center'}
                    justifyContent={'center'}
                    sx={{
                        display: 'flex',
                        width: 36,
                        height: 36,
                        backgroundColor: '#F5F5F5',
                        borderRadius: '50%',
                        flexShrink: 0,
                    }}
                >
                    <BaseTooltip
                        title={isRead ? t('tooltip.markAsUnread') : t('tooltip.markAsRead')}
                    >
                        <IconButton onClick={handleRead}>
                            <Image
                                src={
                                    isRead
                                        ? '/common/icon-ic-bell.svg'
                                        : '/common/icon-ic-bell-badge-outline.svg'
                                }
                                alt="bell"
                                width={24}
                                height={24}
                                onError={e =>
                                    (e.currentTarget.src =
                                        'https://placehold.co/24x24/F5F5F5/333?text=🔔')
                                }
                            />
                        </IconButton>
                    </BaseTooltip>
                </Box>
                <Stack gap={1} sx={{ minWidth: 0 }}>
                    <Typography variant="body8" color={'text_60'}>
                        {dayjs(registerDate).format('YYYY. M. D.  H:mm')}
                    </Typography>

                    {renderContent()}
                </Stack>
            </Stack>
        );
    },
    (prev, next) => {
        return (
            prev.notification.notificationSeq === next.notification.notificationSeq &&
            prev.notification.isRead === next.notification.isRead
        );
    }
);

export type NotificationsProps = {
    notificationList: NotificationRow[];
    onReload: () => unknown;
    onToggleRead: NotificationItemProps['onToggleRead'];
    unreadCount?: number;
    onUnreadCountChange?: (count: number) => void;
    /** 읽은 알림도 보이는지(true = 전체, false = 안 읽은 것만). 스위치 문구는 "안 읽은 알림만 표시" 라 반대로 넘긴다 */
    isRead: boolean;
    setIsRead: Dispatch<SetStateAction<boolean>>;
    loading: boolean;
};

export default function Notifications({
    notificationList,
    onReload,
    onToggleRead,
    unreadCount = 0,
    onUnreadCountChange,
    isRead,
    setIsRead,
    loading,
}: NotificationsProps) {
    const t = useTranslations();
    const { showSnackbar } = useSnackbarContext();

    const groupedNotifications = useMemo(
        () => groupNotificationsByDate(notificationList, t),
        [notificationList]
    );
    const handleAllRead = async () => {
        const res = await api.Patch(`notifications/read-all`, {});
        if (isAxiosResponse(res) && res.status === 200) {
            onUnreadCountChange?.(0); // read-all 응답에는 개수가 없다. 모두 읽었으므로 0

            await onReload();
        }
    };

    return (
        <Box
            sx={{
                width: '100%',
                display: 'flex',
                flexDirection: 'column',
                gap: 2,
                pt: {
                    md: '86px',
                    xs: '82px',
                },
                //  상단 패딩 + tab메뉴 높이 + 기본 패딩
            }}
        >
            <Stack direction={'row'} alignItems={'center'} gap={6}>
                <StyledButton
                    variant="outlined"
                    size="small"
                    sx={{ height: { xs: 32, md: 24 }, px: 2 }}
                    onClick={handleAllRead}
                    startIcon={
                        <Image
                            src={'/common/icon-ic-bell-outline.svg'}
                            alt="mark as read"
                            width={16}
                            height={16}
                        />
                    }
                >
                    <Typography variant={'body9'} color={'text_80'} noWrap>
                        {t('notifications.markAllAsReadButton')}
                    </Typography>
                </StyledButton>
                <Stack direction={'row'} alignItems={'center'} gap={2}>
                    <Typography variant={'body5'} color={'text_60'} component={'span'}>
                        {t('notifications.toggleReadStatusButton')}&nbsp;
                        {/* 개수가 바뀌어도 옆 스위치가 밀리지 않도록 표기 상한(999+) 기준 최소 폭 지정 */}
                        <Typography
                            variant={'body4'}
                            color={'text_60'}
                            component={'span'}
                            sx={{ display: 'inline-block', minWidth: 48 }}
                        >
                            ({formatUnreadCount(unreadCount)})
                        </Typography>
                    </Typography>

                    <StyledSwitchButton checked={!isRead} onChange={() => setIsRead(!isRead)} />
                </Stack>
            </Stack>

            <Box
                display={'flex'}
                flexDirection={'column'}
                pb={16}
                gap={{
                    xs: 5,
                    md: '32px',
                }}
            >
                {loading ? (
                    <Stack
                        direction="column"
                        justifyContent={'center'}
                        alignItems={'center'}
                        sx={{ width: '100%', minHeight: '400px' }}
                    >
                        <Typography variant={'body1'} color={'text_60'}>
                            Loading...
                        </Typography>
                    </Stack>
                ) : Object.keys(groupedNotifications).length > 0 ? (
                    Object.entries(groupedNotifications).map(([date, notifications]) => (
                        <Box
                            key={date}
                            mt={2}
                            display={'flex'}
                            flexDirection={'column'}
                            sx={{ gap: 2 }}
                        >
                            <Stack justifyContent={'center'} sx={{ minHeight: 32 }}>
                                <Typography variant="subtitle3" color="text_60">
                                    {date}
                                </Typography>
                            </Stack>

                            {notifications.map(notification => (
                                <NotificationItem
                                    key={notification.notificationSeq}
                                    notification={notification}
                                    onToggleRead={onToggleRead}
                                    onUnreadCountChange={onUnreadCountChange}
                                    showSnackbar={showSnackbar}
                                />
                            ))}
                        </Box>
                    ))
                ) : (
                    <Stack
                        direction="column"
                        justifyContent={'center'}
                        alignItems={'center'}
                        gap={4}
                        sx={{ width: '100%', mt: '143px' }}
                    >
                        <Image
                            src={'/common/img-img-inbox-empty.svg'}
                            alt={'empty'}
                            width={267}
                            height={120}
                        />
                        <Typography variant={'body5'} color={'text_60'}>
                            {t('notifications.emptyMessage.unread')}
                        </Typography>
                    </Stack>
                )}
            </Box>
        </Box>
    );
}
