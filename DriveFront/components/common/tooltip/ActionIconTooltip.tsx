// 액션 아이콘 메뉴 전용 툴팀 컴포넌트 (각 row 액션메뉴)
import type { TooltipProps } from '@mui/material';
import { BaseTooltip } from './BaseTooltip';

export type ActionIconTooltipProps = Pick<TooltipProps, 'title' | 'children'>;

export const ActionIconTooltip = ({ title, children }: ActionIconTooltipProps) => (
    <BaseTooltip title={title}>{children}</BaseTooltip>
);
