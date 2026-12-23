import { isValidElement } from 'react';
import { Tooltip } from '@mui/material';
import type { TooltipProps } from '@mui/material';

type BaseTooltipProps = TooltipProps;

/** 비활성 요소는 마우스 이벤트를 받지 않아 툴팁이 뜨지 않으므로 span 으로 감싼다 */
const isDisabledElement = (children: TooltipProps['children']) =>
    isValidElement<{ disabled?: unknown }>(children) && !!children.props.disabled;

export const BaseTooltip = ({ title, children, ...props }: BaseTooltipProps) => (
    <Tooltip title={title} disableInteractive {...props}>
        {isDisabledElement(children) ? <span>{children}</span> : children}
    </Tooltip>
);
