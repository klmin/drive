import type { ReactNode } from 'react';
import type { CountryCodes } from '@/constants/COUNTRY_CODES';

/** CountrySelect.js 를 옮길 때까지 쓰는 임시 타입(설계 §2-1) */

export type CountryCode = (typeof CountryCodes)[number];

/** 국가 번호 선택 — 고르면 setCountryCode 와 handleChange(`{ target: { name: 'countryCode', value } }`)를 부른다 */
declare const CountrySelect: (props: {
    countryCode: CountryCode | null | undefined;
    setCountryCode?: (country: CountryCode) => void;
    handleChange?: (e: { target: { name: 'countryCode'; value: CountryCode } }) => void;
}) => ReactNode;
export default CountrySelect;
