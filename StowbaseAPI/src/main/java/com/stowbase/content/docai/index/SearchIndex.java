package com.stowbase.content.docai.index;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * 검색 색인 포트(파생 색인 — 원본은 PG). 구현은 OpenSearch.
 * 문서는 파일당 FILE 1개 + CHUNK n개이고, 모두 파일 메타(소유자·상위 폴더)를 가진다.
 */
public interface SearchIndex {

    /** alias·인덱스가 없으면 만든다(여러 인스턴스가 동시에 불러도 안전) */
    void ensureIndex();

    /**
     * 파일의 문서를 이번 내용으로 바꾼다 — 새 문서를 쓴 뒤 같은 파일의 다른 내용(contentRev) 문서를 지운다.
     *
     * @param fileVector 파일 대표 벡터({@link FileVector}) — null 이면 유사 문서 대상에서 빠진다
     */
    void replaceDocument(IndexedFile file, float[] fileVector, List<IndexedChunk> chunks);

    /** 파일 하나의 메타(이름·위치·소유자) 갱신 */
    void updateFileMeta(IndexedFile meta);

    /** 폴더 이동 — 그 폴더 아래 문서의 상위 경로 앞부분을 newPrefix(폴더 자신 앞까지)로 바꾸고 소유자를 바꾼다 */
    void moveSubtree(long folderSeq, List<Long> newPrefix, int driveUserSeq);

    void deleteResources(Collection<Long> resourceSeqs);

    /** 폴더 아래 문서 전부 */
    void deleteSubtree(long folderSeq);

    void deleteByOwner(int driveUserSeq);

    /**
     * 키워드(BM25) 청크 검색 — 본문과 파일 이름.
     *
     * @param minTermMatchPercent 청크가 포함해야 하는 질문 낱말 비율(%) — 낱말이 2개 이하면 모두
     */
    List<ChunkHit> matchChunks(String text, SearchScope scope, int size, int minTermMatchPercent);

    /**
     * 벡터(kNN) 청크 검색 — 권한 필터를 kNN 안에 넣어 걸러진 뒤에도 size 개를 채운다.
     *
     * @param minSimilarity 코사인 유사도 하한(-1~1) — 이보다 먼 청크는 size 를 못 채워도 버린다
     */
    List<ChunkHit> nearestChunks(float[] vector, SearchScope scope, int size, double minSimilarity);

    /** 파일 대표 벡터 — 색인되지 않았거나 대표 벡터가 없던 때(유사 문서 도입 전) 색인됐으면 empty */
    Optional<float[]> fileVector(long resourceSeq);

    /**
     * 유사 문서 — 대표 벡터가 가까운 파일(kNN, 권한 필터는 탐색 중에). 기준 파일은 뺀다.
     *
     * @param minSimilarity 코사인 유사도 하한 — 이보다 먼 파일은 size 를 못 채워도 버린다
     */
    List<SimilarFile> nearestFiles(
            float[] vector, SearchScope scope, int size, double minSimilarity, long excludeResourceSeq);

    /** 본문 검색 — 낱말이 모두 있는 파일과 맞은 부분 하이라이트. 낱말이 한 청크에 모인 파일이 먼저, 흩어진 파일이 그다음. 각각 점수 순 */
    List<FileMatch> matchFiles(String text, SearchScope scope, int size);

    /** 쓰기를 바로 검색에 보이게(테스트·측정) */
    void refresh();
}
