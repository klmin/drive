package com.stowbase.content.docai.index;

/**
 * 본문 검색 결과 — 파일당 1건(가장 잘 맞는 청크).
 *
 * @param highlight 맞은 부분 앞뒤 한 조각. 맞은 낱말은 {@code <em>}…{@code </em>} 로 감싸고 나머지는 HTML 이스케이프돼 있다
 */
public record FileMatch(int driveUserSeq, long resourceSeq, String highlight) {}
