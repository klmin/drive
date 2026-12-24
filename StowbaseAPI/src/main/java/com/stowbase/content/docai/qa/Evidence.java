package com.stowbase.content.docai.qa;

/**
 * 답변 근거 — 프롬프트에서 [no] 로 인용한다.
 *
 * @param no 1부터. 답변의 [n] 과 응답 출처 목록의 번호가 같다
 */
public record Evidence(int no, String fileName, Integer pageNo, String content) {}
