import type { ReactNode } from 'react';
import { FormControl, FormControlLabel, RadioGroup, Stack, Typography } from '@mui/material';
import { useTranslations } from 'use-intl';
import palette from '@/shared/theme/palette';
import StyledRadioButton from '@/shared/components/button/StyledRadioButton';

/** 보안 설정 화면(악성코드 검사·민감정보 탐지)이 같이 쓰는 카드·제목·라디오 */

export const card = {
    border: `1px solid ${palette.control_border_normal}`,
    borderRadius: 2,
    p: 6,
    background: palette.white,
};

type CardTitleProps = {
    title: ReactNode;
    description?: ReactNode;
};

export function CardTitle({ title, description }: CardTitleProps) {
    return (
        <Stack spacing={0.5} sx={{ mb: 3 }}>
            <Typography variant="body3" color="text_80">
                {title}
            </Typography>
            {description && (
                <Typography variant="body7" color="text_60" sx={{ whiteSpace: 'pre-line' }}>
                    {description}
                </Typography>
            )}
        </Stack>
    );
}

/** 사용/사용 안 함 라디오 — 값은 'true'·'false' 문자열 */
type OnOffProps = {
    name: string;
    value: 'true' | 'false' | string;
    onChange: (value: string) => void;
    disabled?: boolean;
};

export function OnOff({ name, value, onChange, disabled }: OnOffProps) {
    const t = useTranslations();
    return (
        <FormControl disabled={disabled} sx={disabled ? { opacity: 0.6 } : undefined}>
            <RadioGroup
                row
                name={name}
                value={value}
                onChange={e => onChange(e.target.value)}
                sx={{ gap: 3, py: 1 }}
            >
                {['true', 'false'].map(v => (
                    <FormControlLabel
                        key={v}
                        value={v}
                        control={<StyledRadioButton />}
                        label={
                            <Typography variant="body5" color="text_80">
                                {t(
                                    v === 'true'
                                        ? 'common.status.enabled'
                                        : 'common.status.disabled'
                                )}
                            </Typography>
                        }
                    />
                ))}
            </RadioGroup>
        </FormControl>
    );
}

/** 값 여러 개 중 하나 — options: [{ value, label }] */
export type ChoiceOption = {
    value: string;
    label: ReactNode;
};

type ChoiceProps = {
    name: string;
    value: string;
    onChange: (value: string) => void;
    options: readonly ChoiceOption[];
    disabled?: boolean;
};

export function Choice({ name, value, onChange, options, disabled }: ChoiceProps) {
    return (
        <FormControl disabled={disabled} sx={disabled ? { opacity: 0.6 } : undefined}>
            <RadioGroup
                row
                name={name}
                value={value}
                onChange={e => onChange(e.target.value)}
                sx={{ gap: 3, py: 1 }}
            >
                {options.map(option => (
                    <FormControlLabel
                        key={option.value}
                        value={option.value}
                        control={<StyledRadioButton />}
                        label={
                            <Typography variant="body5" color="text_80">
                                {option.label}
                            </Typography>
                        }
                    />
                ))}
            </RadioGroup>
        </FormControl>
    );
}
