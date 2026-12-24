import { Autocomplete, Typography } from '@mui/material';
import { CountryCodes } from '@/shared/constants/COUNTRY_CODES';
import StyledTextField from './StyledTextField';
import typography from '@/shared/theme/typography';

export type CountryCode = (typeof CountryCodes)[number];

export type CountrySelectProps = {
    countryCode: CountryCode | null | undefined;
    setCountryCode?: (country: CountryCode) => void;
    /** 고르면 `{ target: { name: 'countryCode', value } }` 로 부른다 */
    handleChange?: (e: { target: { name: 'countryCode'; value: CountryCode } }) => void;
};

/** 국가 번호 선택 — typography.body5 가 fontWeight 를 정하므로 따로 주지 않는다 */
export default function CountrySelect({
    countryCode,
    setCountryCode,
    handleChange,
}: CountrySelectProps) {
    return (
        // 지우기 버튼은 숨기되(disableClearable) 아직 고르지 않은 값(null)도 받는다 — DisableClearable 를 boolean 으로 둔다
        <Autocomplete<CountryCode, false, boolean, false>
            options={CountryCodes}
            getOptionLabel={option => `${option.name} (${option.value})`}
            isOptionEqualToValue={(option, value) =>
                option.value === value.value && option.name === value.name
            }
            disableClearable
            value={countryCode}
            onChange={(e, newValue) => {
                if (!newValue) return;

                if (setCountryCode) {
                    setCountryCode(newValue); // 선택된 국가 코드 상태 저장
                }

                if (handleChange) {
                    handleChange({
                        target: {
                            name: 'countryCode',
                            value: newValue,
                        },
                    });
                }
            }}
            noOptionsText={
                <Typography
                    sx={{
                        color: 'text.primary',
                        ...typography.body5,
                    }}
                >
                    No Options
                </Typography>
            }
            renderInput={params => (
                <StyledTextField
                    {...params}
                    variant="outlined"
                    sx={{
                        ...(handleChange && { height: 40 }),
                        minWidth: 180,
                        backgroundColor: '#f5f5f5',
                        '& fieldset': { border: 'none' },
                    }}
                    InputProps={{
                        ...params.InputProps,
                        sx: {
                            color: 'text.primary',
                            ...typography.body5, // 옵션 리스트와 동일한 스타일 적용

                            // Autocomplete에서 화살표 위치가 포커스 전/후 바뀌는 문제를 방지하기 위한 override
                            '& .MuiAutocomplete-inputRoot': {
                                paddingBlock: '5.55px !important', // 포커스 전/후 패딩 값 동일하게 맞춤
                            },
                            '& .MuiAutocomplete-inputRoot.Mui-focused': {
                                paddingBlock: '5.55px !important', // 포커스 시 변경되던 값 override (4.55px -> 5.55px)
                            },
                            '& .MuiAutocomplete-endAdornment': {
                                right: '0.9375rem !important', // 포커스 전/후 동일하게
                            },
                        },
                    }}
                />
            )}
            renderOption={(props, option) => (
                <li {...props} key={`${option.name}-${option.value}`}>
                    <Typography
                        sx={{
                            color: 'text.primary',
                            ...typography.body5,
                        }}
                    >
                        {option.name} ({option.value})
                    </Typography>
                </li>
            )}
            slotProps={{
                popupIndicator: { title: '' },
                clearIndicator: { title: '' },
            }}
        />
    );
}
