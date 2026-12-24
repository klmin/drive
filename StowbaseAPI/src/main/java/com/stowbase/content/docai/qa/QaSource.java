package com.stowbase.content.docai.qa;

/**
 * 답변 출처 — 답변의 [no] 와 번호가 같다.
 *
 * @param driveUserSeq 파일이 있는 드라이브 소유자 — 파일을 열 때 ss 로 넘긴다
 * @param snippet      근거 청크 앞부분
 */
public record QaSource(int no, int driveUserSeq, long resourceSeq, String name, Integer pageNo, String snippet) {}
