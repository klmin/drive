// resource 폴더 하위에 위치 (적절한 위치인지 검토 필요)

import { useRouter } from '@/shared/hooks/useRouter';
import ActionIconButton from '@/shared/components/tooltip/ActionIconButton';
import { useTranslations } from 'use-intl';
import type { ResourceItem } from '@/types/resource';

type ActionContext = 'DEFAULT' | 'STARRED' | 'TRASH';

type ActionPolicy = {
    showPreview: boolean;
    showDownload: boolean;
    showShare: boolean;
    showStar: boolean;
    showRestore: boolean;
    showHardDelete: boolean;
};

export type ResourceActionButtonsProps<T extends ResourceItem> = {
    item: T;
    disablePreview: (item: T) => boolean;
    disableDownload: (item: T) => boolean;
    disableShare: (item: T) => boolean;
    onPreview: (item: T) => unknown;
    onDownload: (item: T) => unknown;
    onShare: (item: T) => unknown;
    /** 휴지통 목록에서만 쓴다 */
    onRestore?: (item: T) => unknown;
    /** 휴지통 목록에서만 쓴다 */
    onHardDelete?: (item: T) => unknown;
    onToggleStar: (item: T) => unknown;
    shareEnabled?: boolean;
};

export const ResourceActionButtons = <T extends ResourceItem>({
    item,
    disablePreview,
    disableDownload,
    disableShare,
    onPreview,
    onDownload,
    onShare,
    onRestore,
    onHardDelete,
    onToggleStar,
    shareEnabled,
}: ResourceActionButtonsProps<T>) => {
    const router = useRouter();
    const t = useTranslations();

    const getActionContextByPath = (pathname: string): ActionContext => {
        switch (pathname) {
            case '/home':
            case '/drive':
            case '/recent':
            case '/search':
            case '/shared':
                return 'DEFAULT';

            case '/starred':
                return 'STARRED';

            case '/trash':
                return 'TRASH';

            default:
                return 'DEFAULT';
        }
    };
    const actionContext = getActionContextByPath(router.pathname);

    const actionPolicy: Record<ActionContext, ActionPolicy> = {
        DEFAULT: {
            showPreview: true,
            showDownload: true,
            showShare: true,
            showStar: true,
            showRestore: false,
            showHardDelete: false,
        },
        STARRED: {
            showPreview: true,
            showDownload: true,
            showShare: true,
            showStar: true,
            showRestore: false,
            showHardDelete: false,
        },
        TRASH: {
            showPreview: true,
            showDownload: true,
            showShare: false,
            showStar: false,
            showRestore: true,
            showHardDelete: true,
        },
    };

    const policy = actionPolicy[actionContext];

    return (
        <>
            {policy.showPreview && (
                <ActionIconButton
                    title={t('common.action.previewOpen')}
                    disabled={disablePreview(item)}
                    onClick={() => onPreview(item)}
                    icon="/common/icon-ic-preview.svg"
                />
            )}
            {policy.showDownload && (
                <ActionIconButton
                    title={t('common.action.download')}
                    disabled={disableDownload(item)}
                    onClick={() => onDownload(item)}
                    icon="/common/icon-ic-download.svg"
                />
            )}
            {shareEnabled && policy.showShare && (
                <ActionIconButton
                    title={t('common.action.share')}
                    disabled={disableShare(item)}
                    onClick={() => onShare(item)}
                    icon="/common/icon-ic-share-outline.svg"
                />
            )}
            {policy.showStar && (
                <ActionIconButton
                    title={
                        item.isStarred || actionContext === 'STARRED'
                            ? t('actionIconTooltip.removeToStarred')
                            : t('common.action.addStarred')
                    }
                    onClick={() => onToggleStar(item)}
                    icon={
                        item.isStarred || actionContext === 'STARRED'
                            ? '/common/icon-ic-star_active.svg'
                            : '/common/icon-ic-star-outline.svg'
                    }
                />
            )}
            {policy.showRestore && (
                <ActionIconButton
                    title={t('common.action.restore')}
                    onClick={() => onRestore?.(item)}
                    icon="/common/icon-ic-update.svg"
                />
            )}
            {policy.showHardDelete && (
                <ActionIconButton
                    title={t('common.action.hardDelete')}
                    onClick={() => onHardDelete?.(item)}
                    icon="/common/icon-ic-trash-outline.svg"
                />
            )}
        </>
    );
};
