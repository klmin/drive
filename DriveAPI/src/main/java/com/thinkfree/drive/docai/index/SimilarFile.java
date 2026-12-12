package com.thinkfree.drive.docai.index;

/**
 * 유사 문서 검색 결과 한 건(파일 단위).
 *
 * @param driveUserSeq 파일이 있는 드라이브 소유자(공유받은 파일이면 공유한 사람) — 권한 재확인·파일 열기(ss)에 쓴다
 * @param similarity   기준 파일과의 코사인 유사도(-1~1, 같은 내용이면 1)
 */
public record SimilarFile(int driveUserSeq, long resourceSeq, String name, double similarity) {
}
