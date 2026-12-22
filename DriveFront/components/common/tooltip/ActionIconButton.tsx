import { IconButton } from '@mui/material';
import type { SxProps, Theme } from '@mui/material';
import type { MouseEventHandler, ReactNode } from 'react';
import Image from '@/components/common/Image';
import { ActionIconTooltip } from '@/components/common/tooltip/ActionIconTooltip';

export type ActionIconButtonProps = {
    title: ReactNode;
    /** 아이콘 이미지 경로 */
    icon: string;
    /** 없으면 title 이 문자열일 때 그것을 쓴다 */
    alt?: string;
    onClick?: MouseEventHandler<HTMLButtonElement>;
    disabled?: boolean;
    sx?: SxProps<Theme>;
};

/** 툴팁 달린 20px 아이콘 버튼 */
export default function ActionIconButton({
    title,
    icon,
    alt,
    onClick,
    disabled,
    sx,
}: ActionIconButtonProps) {
    return (
        <ActionIconTooltip title={title}>
            <span>
                <IconButton
                    sx={[{ p: '6px' }, ...(Array.isArray(sx) ? sx : [sx])]}
                    disabled={disabled}
                    onClick={onClick}
                >
                    <Image
                        src={icon}
                        alt={alt || (typeof title === 'string' ? title : '')}
                        width={20}
                        height={20}
                    />
                </IconButton>
            </span>
        </ActionIconTooltip>
    );
}
