import type { Schemas } from '@/types/api';

/**
 * 목록·다이얼로그가 주고받는 리소스 한 행. 목록마다 응답 DTO 가 달라(내 드라이브·공유·휴지통·최근·중요·상세)
 * 공통으로 읽는 필드만 선택으로 둔다 — 어느 DTO 든 그대로 넘길 수 있다.
 */
export type ResourceItem = Partial<
    Pick<
        Schemas['ResourceListResponse'],
        | 'resourceSeq'
        | 'resourceType'
        | 'resourceName'
        | 'userSeq'
        | 'parentFolderSeq'
        | 'ext'
        | 'canEdit'
        | 'isStarred'
        | 'resourceLocation'
        | 'malwareStatus'
    >
> & {
    /** 공유받은 항목의 소유자(공유·최근·중요 목록) */
    sharedByUserSeq?: number | null;
    /** 휴지통 항목 */
    deleteDate?: string | null;
    starredSeq?: number | null;
};
