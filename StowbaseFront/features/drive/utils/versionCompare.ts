/** 본문을 꺼내 비교할 수 있는 형식 — 서버(stowbase.document.extract.supported-ext)의 기본값과 같다. 최종 판단은 서버가 한다 */
const COMPARABLE_EXT = new Set([
    'pdf',
    'docx',
    'doc',
    'pptx',
    'ppt',
    'xlsx',
    'xls',
    'hwp',
    'hwpx',
    'txt',
    'md',
    'csv',
    'html',
]);

export const isComparable = (ext: string | null | undefined): boolean =>
    COMPARABLE_EXT.has(ext?.toLowerCase() ?? '');

type Numbered = { versionNumber?: number | null };

/** 고른 순서와 무관하게 [앞 버전, 뒤 버전] */
export const inOrder = <T extends Numbered>(one: T, other: T): [T, T] =>
    (one.versionNumber ?? 0) <= (other.versionNumber ?? 0) ? [one, other] : [other, one];
