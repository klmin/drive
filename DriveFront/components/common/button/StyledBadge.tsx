import { Box, Typography } from '@mui/material';
import type { SxProps, Theme } from '@mui/material';
import type { ReactNode } from 'react';

export type StyledBadgeProps = {
    bg: string;
    borderColor: string;
    color: string;
    children: ReactNode;
    /** 바깥 Box 에 덧붙일 스타일 — 기본 스타일 뒤에 얹는다 */
    sx?: SxProps<Theme>;
};

export default function StyledBadge({ bg, borderColor, color, children, sx }: StyledBadgeProps) {
    return (
        <Box
            sx={[
                {
                    display: 'inline-flex',
                    alignItems: 'center',
                    justifyContent: 'center',
                    px: '8px',
                    py: '2px',
                    bgcolor: bg,
                    borderRadius: '100px',
                    outline: `1px solid ${borderColor}`,
                    outlineOffset: '-1px',
                },
                ...(Array.isArray(sx) ? sx : [sx]),
            ]}
        >
            <Typography sx={{ fontSize: 12, fontWeight: 500, lineHeight: '16px', color }}>
                {children}
            </Typography>
        </Box>
    );
}
