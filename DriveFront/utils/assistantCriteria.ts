/**
 * AI 어시스턴트 찾기 조건(criteria) — 칩 수정·재검색 요청·검색 화면 링크(docs/design/ai-assistant-nl-search.md §5, §10).
 * 화면은 조건을 해석하지 않는다: 서버가 준 criteria 에서 칩 하나를 빼거나 소유자를 고르고, 다시 서버가 검증한다.
 */

import type { Schemas } from '@/types/api';

/** 모든 필드에 null 을 허용 — 화면이 칩을 지울 때 null 로 둔다(생성 타입은 null 을 모른다: 1b 단계) */
type Nullable<T> = { [K in keyof T]?: T[K] | null };

/** 서버가 준 찾기 조건(화면에서 칩을 뺀 것 포함) */
export type AssistantCriteria = Nullable<Schemas['Criteria']>;
export type CriteriaRequest = Nullable<Schemas['SearchCriteriaRequest']>;
export type CriteriaOwner = Schemas['Owner'];

/** 지울 수 있는 칩 — 정렬은 조건이 아니라 순서라 세지 않는다(마지막 조건 칩은 지울 수 없다: 빈 조건은 서버가 거절) */
export const CRITERIA_CHIPS = ['keyword', 'fileType', 'resourceType', 'owner', 'period'] as const;
export type CriteriaChip = (typeof CRITERIA_CHIPS)[number];

const DEFAULT_SORT = { sortBy: 'UPDATE', sortOrder: 'DESC' } as const;

export const hasChip = (criteria: AssistantCriteria, chip: CriteriaChip): boolean =>
    chip === 'owner'
        ? !!criteria.ownerQuery || (criteria.owners?.length ?? 0) > 0
        : chip === 'period'
          ? !!criteria.from && !!criteria.to
          : !!criteria[chip];

export const isDefaultSort = (criteria: AssistantCriteria): boolean =>
    !criteria.sortBy ||
    (criteria.sortBy === DEFAULT_SORT.sortBy && criteria.sortOrder === DEFAULT_SORT.sortOrder);

/** 서버 criteria → 재검색 요청 body(SearchCriteriaRequest). 소유자는 ID 로 보낸다(서버가 테넌트 재확인) */
export const toCriteriaRequest = (criteria: AssistantCriteria): CriteriaRequest => ({
    keyword: criteria.keyword ?? null,
    fileType: criteria.fileType ?? null,
    resourceType: criteria.resourceType ?? null,
    ownerQuery: criteria.ownerQuery ?? null,
    ownerIds: (criteria.owners ?? []).map(o => o.userId as string),
    period: criteria.period ?? null,
    from: criteria.from ?? null,
    to: criteria.to ?? null,
    sortBy: criteria.sortBy ?? null,
    sortOrder: criteria.sortOrder ?? null,
});

/** 칩 하나를 뺀 조건 */
export const withoutChip = (
    criteria: AssistantCriteria,
    chip: CriteriaChip | 'sort'
): AssistantCriteria => {
    switch (chip) {
        case 'owner':
            return { ...criteria, ownerQuery: null, owners: [] };
        case 'period':
            return { ...criteria, period: null, from: null, to: null };
        case 'sort':
            return { ...criteria, sortBy: null, sortOrder: null };
        default:
            return { ...criteria, [chip]: null };
    }
};

/** 동명이인 중 한 명만 남긴 조건 */
export const withOwner = (
    criteria: AssistantCriteria,
    owner: CriteriaOwner
): AssistantCriteria => ({ ...criteria, owners: [owner] });

/**
 * 같은 조건의 검색 화면 쿼리(/search) — 거기서 나머지 결과와 우클릭 메뉴를 쓴다.
 * 검색 화면은 소유자를 한 명만, 대화 범위는 받지 못한다: 빠진 것은 notApplied 로 알려 화면이 안내한다.
 */
export const toSearchPageQuery = (
    criteria: AssistantCriteria,
    { scoped = false }: { scoped?: boolean } = {}
): { query: Record<string, string>; notApplied: string[] } => {
    const owners = criteria.owners ?? [];
    const single = owners.length === 1 ? owners[0] : null;
    const query: Record<string, string> = Object.fromEntries(
        Object.entries({
            st: 'ALL',
            sk: criteria.keyword,
            ft: criteria.fileType?.toLowerCase(),
            rt: criteria.resourceType,
            oi: single?.userId,
            oin: single ? (single.name ?? single.userId) : undefined,
            sd: criteria.from,
            ed: criteria.to,
            sb: (criteria.sortBy ?? DEFAULT_SORT.sortBy).toLowerCase(),
            so: (criteria.sortOrder ?? DEFAULT_SORT.sortOrder).toLowerCase(),
        }).filter((entry): entry is [string, string] => entry[1] != null && entry[1] !== '')
    );
    const notApplied = [owners.length > 1 && 'owners', scoped && 'scope'].filter((v): v is string =>
        Boolean(v)
    );
    return { query, notApplied };
};
