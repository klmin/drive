/**
 * AI 어시스턴트 범위 ↔ URL 쿼리(scope=ss:seq,ss:seq) — 우클릭 "AI 에게 묻기"가 고른 파일·폴더를 새 대화 범위로 넘긴다.
 */

/** 대화 범위 한 칸 — ss 는 드라이브 소유자 */
export type ScopeKey = { ss: number; resourceSeq: number };

/** 범위로 고를 수 있는 목록 항목 */
export type ScopeItem = {
    sharedByUserSeq?: number | string | null;
    userSeq?: number | string | null;
    resourceSeq: number | string;
};

/** 목록 항목 → 범위 키. ss 는 리소스가 있는 드라이브 소유자(공유받은 항목이면 공유한 사람) */
export const toScopeKey = (item: ScopeItem): ScopeKey => ({
    ss: Number(item.sharedByUserSeq ?? item.userSeq),
    resourceSeq: Number(item.resourceSeq),
});

export const toScopeParam = (items: ScopeItem[]): string =>
    items
        .map(toScopeKey)
        .map(k => `${k.ss}:${k.resourceSeq}`)
        .join(',');

export const parseScopeParam = (param: unknown): ScopeKey[] =>
    String(param || '')
        .split(',')
        .map(part => part.split(':').map(Number))
        .filter(
            ([ss, resourceSeq]) =>
                Number.isInteger(ss) && Number.isInteger(resourceSeq) && ss > 0 && resourceSeq > 0
        )
        .map(([ss, resourceSeq]) => ({ ss, resourceSeq }));
