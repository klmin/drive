import { SvgIcon } from '@mui/material';
import type { SvgIconProps } from '@mui/material';

export type ArrowDirection = 'up' | 'down' | 'left' | 'right';

const ROTATION: Partial<Record<ArrowDirection, number>> = { up: 180, right: -90, left: 90 };

export type ArrowIconProps = SvgIconProps & { direction?: ArrowDirection };

/** 끝이 둥근 화살표 — 시안 갈매기 모양, MUI 기본 아이콘과 두께·곡률이 다르다. 기본 아래 방향. */
const ArrowIcon = ({ direction = 'down', sx, ...props }: ArrowIconProps) => {
    const rotation = ROTATION[direction];
    return (
        <SvgIcon
            {...props}
            viewBox="0 0 16 16"
            // 아래 방향은 transform 을 두지 않는다 — Select 의 열림 회전(.MuiSelect-iconOpen)을 덮지 않도록
            sx={[
                rotation !== undefined && { transform: `rotate(${rotation}deg)` },
                ...(Array.isArray(sx) ? sx : [sx]),
            ]}
        >
            <path
                d="M7.99845 8.87857L10.7941 6.08271C10.8892 5.98776 11.0087 5.93914 11.1526 5.93685C11.2964 5.93468 11.4181 5.9833 11.5176 6.08271C11.617 6.18224 11.6667 6.30282 11.6667 6.44444C11.6667 6.58607 11.617 6.70665 11.5176 6.80617L8.43276 9.891C8.36847 9.95518 8.30069 10.0005 8.22942 10.0269C8.15815 10.0533 8.08116 10.0665 7.99845 10.0665C7.91574 10.0665 7.83875 10.0533 7.76747 10.0269C7.6962 10.0005 7.62842 9.95518 7.56413 9.891L4.4793 6.80617C4.38435 6.71111 4.33573 6.59162 4.33344 6.4477C4.33127 6.3039 4.37989 6.18224 4.4793 6.08271C4.57883 5.9833 4.69941 5.93359 4.84103 5.93359C4.98266 5.93359 5.10324 5.9833 5.20276 6.08271L7.99845 8.87857Z"
                fill="currentColor"
            />
        </SvgIcon>
    );
};

export default ArrowIcon;
