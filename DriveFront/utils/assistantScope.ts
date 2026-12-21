/**
 * AI 어시스턴트 범위 ↔ URL 쿼리(scope=ss:seq,ss:seq) — 우클릭 "AI 에게 묻기"가 고른 파일·폴더를 새 대화 범위로 넘긴다.
 */

/** 목록 항목 → 범위 키. ss 는 리소스가 있는 드라이브 소유자(공유받은 항목이면 공유한 사람) */
export const toScopeKey = item => ({
    ss: Number(item.sharedByUserSeq ?? item.userSeq),
    resourceSeq: Number(item.resourceSeq),
});

export const toScopeParam = items =>
    items
        .map(toScopeKey)
        .map(k => `${k.ss}:${k.resourceSeq}`)
        .join(',');

export const parseScopeParam = param =>
    String(param || '')
        .split(',')
        .map(part => part.split(':').map(Number))
        .filter(
            ([ss, resourceSeq]) =>
                Number.isInteger(ss) && Number.isInteger(resourceSeq) && ss > 0 && resourceSeq > 0
        )
        .map(([ss, resourceSeq]) => ({ ss, resourceSeq }));
