import type { TranslationValues } from 'next-intl';

/**
 * 메시지 키 → 문구. 화면의 `useTranslations()` 결과를 유틸에 넘길 때 받는 쪽 타입.
 * 키는 `messages/{ko,en,es}.json` 의 점 경로(네임스페이스 없이 전체 경로).
 */
export type Translate = (key: string, values?: TranslationValues) => string;
