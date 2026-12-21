'use client';

import { forwardRef } from 'react';
import { Box } from '@mui/material';
import { styled } from '@mui/material/styles';
import TextField from '@mui/material/TextField';
import type { TextFieldProps } from '@mui/material/TextField';
import palette from '@/theme/palette';

/** `select` TextField 에 너비·높이를 더한다. ref 는 입력 요소(inputRef)를 가리킨다 */
export type StyledSelectProps = TextFieldProps & {
    width?: number | string;
    height?: number | string;
};

/** 스타일 계산에 쓰는 크기 — height 는 DOM 으로 넘기지 않는다(width 는 기존처럼 넘어간다) */
type SizeProps = { width?: number | string; height?: number | string };

const TextFieldStyled = styled(TextField, {
    shouldForwardProp: prop => prop !== 'height',
})<SizeProps>(({ height }) => {
    return {
        '& .MuiInputBase-root': {
            height: height || '100%',
            backgroundColor: `${palette.btn_white_bg_normal} !important`,
            border: `1px solid ${palette.control_border_normal}`,
            borderRadius: '4px',

            '& .MuiOutlinedInput-notchedOutline': {
                border: 'none',
            },

            '&:hover': {
                borderColor: palette.control_border_hover,
            },

            '&.Mui-focused': {
                borderColor: palette.control_border_selected,
                borderWidth: '1px',
            },

            '&.Mui-disabled': {
                backgroundColor: `${palette.btn_white_bg_hover} !important`,
                borderColor: palette.control_border_normal,
                '& .MuiSelect-select': {
                    color: palette.text_40,
                    WebkitTextFillColor: palette.text_40,
                },
                '& .MuiSvgIcon-root': {
                    opacity: 0.4,
                },
            },

            '&:before, &:after': {
                display: 'none',
            },
        },

        '& .MuiSelect-select': {
            fontSize: '15px',
            fontWeight: 400,
            lineHeight: '22px',
            color: palette.text_80,
            minHeight: 'unset !important',
            paddingLeft: '0px !important',
            paddingInlineEnd: '24px !important',
            display: 'flex',
            alignItems: 'center',
        },

        '& .MuiSelect-icon': {
            right: '8px',
            color: palette.text_60,
        },

        '& .MuiInputBase-sizeSmall': {
            padding: '0 8px 0 12px',
            borderRadius: '4px',
        },

        // underline variant
        '&.underline .MuiInput-root': {
            borderBottom: `1px solid ${palette.control_border_normal}`,
            backgroundColor: 'transparent !important',
            borderRadius: 0,
            '&:hover': {
                borderBottom: `1px solid ${palette.control_border_hover}`,
            },
            '&.Mui-focused': {
                borderBottom: `2px solid ${palette.control_border_selected}`,
            },
        },
    };
});

const DEFAULT_MENU_PROPS = {
    slotProps: {
        paper: {
            sx: {
                mt: '4px',
                borderRadius: '4px',
                boxShadow: `0px 1px 10px ${palette.control_border_normal}`,
                outline: `1px ${palette.control_border_normal} solid`,
                outlineOffset: '-1px',
                py: '8px',
                px: '1px',
                '& .MuiMenuItem-root': {
                    height: '40px',
                    pl: '12px',
                    pr: '8px',
                    fontSize: '15px',
                    fontWeight: 400,
                    lineHeight: '22px',
                    color: palette.text_80,
                    backgroundColor: `${palette.white} !important`,
                    '&:hover': {
                        backgroundColor: `${palette.btn_white_bg_hover} !important`,
                    },
                    '&.Mui-selected': {
                        backgroundColor: `${palette.btn_white_bg_selected} !important`,
                        '&:hover': {
                            backgroundColor: `${palette.btn_white_bg_selected} !important`,
                        },
                    },
                },
                '& .MuiDivider-root': {
                    borderColor: palette.divider_8,
                    my: '4px',
                },
            },
        },
    },
    MenuListProps: {
        sx: { padding: 0 },
    },
};

const StyledSelect = forwardRef<HTMLInputElement, StyledSelectProps>(
    ({ width, height, SelectProps, ...props }, ref) => {
        const { size = 'small', slotProps, variant, ...rest } = props;
        // 호출부 paper slotProps 는 객체일 때만 sx 를 합친다(함수형은 기존에도 sx 를 읽지 못했다)
        const callerPaper = SelectProps?.MenuProps?.slotProps?.paper;
        const callerPaperSx =
            callerPaper && typeof callerPaper === 'object' ? callerPaper.sx : undefined;

        const mergedSelectProps = {
            ...SelectProps,
            MenuProps: {
                ...DEFAULT_MENU_PROPS,
                ...SelectProps?.MenuProps,
                slotProps: {
                    paper: {
                        sx: {
                            ...DEFAULT_MENU_PROPS.slotProps.paper.sx,
                            ...callerPaperSx,
                        },
                    },
                },
            },
        };

        return (
            <Box sx={{ width: width || '100%' }}>
                <TextFieldStyled
                    size={size}
                    inputRef={ref}
                    width={width}
                    height={height}
                    {...rest}
                    variant={variant || 'outlined'}
                    SelectProps={mergedSelectProps}
                    slotProps={{
                        ...slotProps,
                        inputLabel: { ...slotProps?.inputLabel, shrink: true },
                    }}
                />
            </Box>
        );
    }
);

StyledSelect.displayName = 'StyledSelect';

export default StyledSelect;
