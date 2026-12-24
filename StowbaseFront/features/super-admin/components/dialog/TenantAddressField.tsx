import type { ChangeEvent } from 'react';
import { Box, FormControl, FormLabel, Typography } from '@mui/material';
import { useTranslations } from 'use-intl';
import StyledTextField from '@/shared/components/input/StyledTextField';
import palette from '@/shared/theme/palette';
import typography from '@/shared/theme/typography';
import { splitTenantAddress } from '@/shared/utils/tenantPrefix';

type FixedPartProps = { text: string; side: 'before' | 'after' };

/** 주소에서 바뀌지 않는 부분 — 입력란 앞이나 뒤에 붙여 보여 준다 */
function FixedPart({ text, side }: FixedPartProps) {
    if (!text) return null;
    const joined = side === 'before' ? 'Right' : 'Left';
    return (
        <Box
            sx={{
                height: 40,
                px: '14px',
                display: 'flex',
                alignItems: 'center',
                bgcolor: palette.btn_white_bg_hover,
                border: `1px solid ${palette.control_border_normal}`,
                borderRadius: '4px',
                [`border${joined}`]: 'none',
                [`borderTop${joined}Radius`]: 0,
                [`borderBottom${joined}Radius`]: 0,
                whiteSpace: 'nowrap',
            }}
        >
            <Typography variant="body3" color="text_80">
                {text}
            </Typography>
        </Box>
    );
}

type TenantAddressFieldProps = {
    name: string;
    value: string;
    /** 서버가 준 테넌트 주소 모양(`https://{slug}.example.com`) */
    pattern: string;
    errorMessage: string;
    onChange: (e: ChangeEvent<HTMLInputElement>) => void;
};

/** 테넌트 주소 입력 — 바꿀 수 있는 슬러그만 입력란으로 둔다 */
export default function TenantAddressField({
    name,
    value,
    pattern,
    errorMessage,
    onChange,
}: TenantAddressFieldProps) {
    const t = useTranslations();
    const [before, after] = splitTenantAddress(pattern);
    return (
        <FormControl fullWidth sx={{ display: 'flex', flexDirection: 'column', gap: '10px' }}>
            <FormLabel
                required
                sx={{
                    ...typography.body5,
                    color: palette.text_80,
                    '& .MuiFormLabel-asterisk': { color: palette.status_error, fontWeight: 600 },
                }}
            >
                {t('superAdmin.tenantDialog.tenantDomain.label')}
            </FormLabel>
            <Box sx={{ display: 'flex', flexDirection: 'row' }}>
                <FixedPart text={before} side="before" />
                <StyledTextField
                    name={name}
                    value={value}
                    onChange={onChange}
                    placeholder={t('superAdmin.tenantDialog.tenantDomain.placeholder')}
                    variant="outlined"
                    height={40}
                    error={!!errorMessage}
                    errorMessage={errorMessage}
                    sx={{
                        width: '100%',
                        '& .MuiInputBase-input': { color: palette.text_80 },
                        '& .MuiInputBase-root': {
                            ...(before && {
                                borderTopLeftRadius: '0 !important',
                                borderBottomLeftRadius: '0 !important',
                            }),
                            ...(after && {
                                borderTopRightRadius: '0 !important',
                                borderBottomRightRadius: '0 !important',
                            }),
                        },
                    }}
                />
                <FixedPart text={after} side="after" />
            </Box>
        </FormControl>
    );
}
