import { Radio } from '@mui/material';
import type { RadioProps } from '@mui/material';
import { styled } from '@mui/material/styles';
import palette from '@/shared/theme/palette';

const CustomRadio = styled((props: RadioProps) => <Radio disableRipple {...props} />)(() => ({
    padding: 2,
    color: palette.control_border_normal,
    '&:hover': {
        backgroundColor: 'transparent',
    },
    '&.Mui-checked': {
        color: palette.control_border_selected,
    },
    '& .MuiSvgIcon-root': {
        fontSize: 20,
    },
    // '& .MuiRadio-root': {
    //     color: palette.btn_white_bg_normal,
    // },
}));

/** 물결 효과를 끈 MUI Radio */
export default function StyledRadioButton({
    value,
    checked,
    onChange,
    disabled,
    ...props
}: RadioProps) {
    return (
        <CustomRadio
            value={value}
            checked={checked}
            onChange={onChange}
            disabled={disabled}
            {...props}
        />
    );
}
