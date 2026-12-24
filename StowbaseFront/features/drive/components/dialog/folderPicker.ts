import { getFile } from '@/shared/constants/FILES';
import type { Schemas } from '@/types/api';

/**
 * 대상 폴더 고르기(복사·이동·고정 폴더 다이얼로그)의 목록·경로 한 칸 — 폴더 목록 응답 행이거나 부모 경로(`FolderInfo`).
 * 부모 경로는 `fullPathSeq` 를 잘라 만들어 번호가 문자열일 수 있다.
 */
export type FolderRow = {
    resourceSeq?: number | string | null;
    resourceName?: string | null;
    resourceType?: string | null;
    userSeq?: number | null;
    sharedByUserSeq?: number | null;
    ss?: number | string | null;
    resourceUpdateDate?: string | null;
};

/** 폴더 목록 응답 — 내 드라이브·하위 폴더(`resources`), 공유 문서함 루트(`shared`) */
export type FolderListResponse =
    | Schemas['ApiResponseListResourceListResponse']
    | Schemas['ApiResponseListSharedListResponse'];

/** 폴더 행 아이콘 */
export const FOLDER_ICON_SRC = getFile('folder')?.src ?? '';

/** 지금 보고 있는 폴더 번호(pfs)·소유자(ss) — '' 는 드라이브 루트, undefined 는 아직 정하지 않음 */
export type FolderSeq = number | string | null | undefined;
