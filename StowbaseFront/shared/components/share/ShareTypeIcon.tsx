import { Box } from '@mui/material';
import Image from '@/shared/components/Image';
import palette from '@/shared/theme/palette';

/** 공유 유형 아이콘의 종류 */
export type ShareIconType = 'restricted' | 'internal' | 'public';

type ShareTypeIconProps = {
    type: ShareIconType;
    /** 바깥 박스 크기(px), 기본 32 */
    boxSize?: number;
    /** 바텀시트용 작은 아이콘 */
    isBottomSheet?: boolean;
};

type ShareTypeConfig = {
    icon: string;
    bg: string;
    iconSize: number;
    bottomSheetIconSize: number;
    padding: string;
};

const SHARE_TYPE_CONFIG: Record<ShareIconType, ShareTypeConfig> = {
    restricted: {
        icon: '/common/share/icon-ic-share-restricted.svg',
        bg: palette.share_restricted_bg,
        iconSize: 20,
        bottomSheetIconSize: 15,
        padding: '6px',
    },
    internal: {
        icon: '/common/share/icon-ic-share-internal.svg',
        bg: palette.share_internal_bg,
        iconSize: 20,
        bottomSheetIconSize: 15,
        padding: '6.22px',
    },
    public: {
        icon: '/common/share/icon-ic-share-public.svg',
        bg: palette.share_public_bg,
        iconSize: 20,
        bottomSheetIconSize: 15,
        padding: '7px',
    },
};

/** 공유 유형 아이콘 */
export default function ShareTypeIcon({
    type,
    boxSize = 32,
    isBottomSheet = false,
}: ShareTypeIconProps) {
    const config = SHARE_TYPE_CONFIG[type];
    if (!config) return null;
    const iconSize = isBottomSheet ? config.bottomSheetIconSize : config.iconSize;

    return (
        <Box
            sx={{
                width: boxSize,
                height: boxSize,
                bgcolor: config.bg,
                borderRadius: '6px',
                display: 'flex',
                alignItems: 'center',
                justifyContent: 'center',
                p: config.padding,
                overflow: 'hidden',
                flexShrink: 0,
            }}
        >
            <Image src={config.icon} width={iconSize} height={iconSize} alt={type} />
        </Box>
    );
}
