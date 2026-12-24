package com.stowbase.content.docai.index;

/**
 * 청크 검색 결과 한 건.
 *
 * @param driveUserSeq 파일이 있는 드라이브 소유자(공유받은 파일이면 공유한 사람) — 권한 재확인·파일 열기(ss)에 쓴다
 * @param score        검색 방식 안에서의 점수(방식끼리 비교하지 않는다 — 결합은 순위로)
 */
public record ChunkHit(
        int driveUserSeq, long resourceSeq, String name, int chunkNo, Integer pageNo, String content, double score) {

    /** 같은 청크인지 — 두 검색 결과를 합칠 때의 키 */
    public String key() {
        return resourceSeq + ":" + chunkNo;
    }
}
