package com.thinkfree.drive.docai.index;

import java.util.Collection;
import java.util.List;

/**
 * 검색 색인 포트(파생 색인 — 원본은 PG). 구현은 OpenSearch.
 * 문서는 파일당 FILE 1개 + CHUNK n개이고, 모두 파일 메타(소유자·상위 폴더)를 가진다.
 */
public interface SearchIndex {

    /** alias·인덱스가 없으면 만든다(여러 인스턴스가 동시에 불러도 안전) */
    void ensureIndex();

    /** 파일의 문서를 이번 내용으로 바꾼다 — 새 문서를 쓴 뒤 같은 파일의 다른 내용(contentRev) 문서를 지운다 */
    void replaceDocument(IndexedFile file, List<IndexedChunk> chunks);

    /** 파일 하나의 메타(이름·위치·소유자) 갱신 */
    void updateFileMeta(IndexedFile meta);

    /** 폴더 이동 — 그 폴더 아래 문서의 상위 경로 앞부분을 newPrefix(폴더 자신 앞까지)로 바꾸고 소유자를 바꾼다 */
    void moveSubtree(long folderSeq, List<Long> newPrefix, int driveUserSeq);

    void deleteResources(Collection<Long> resourceSeqs);

    /** 폴더 아래 문서 전부 */
    void deleteSubtree(long folderSeq);

    void deleteByOwner(int driveUserSeq);

    /** 쓰기를 바로 검색에 보이게(테스트·측정) */
    void refresh();
}
