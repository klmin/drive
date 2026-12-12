package com.thinkfree.drive.pii.detect;

/**
 * 검사할 텍스트 한 조각 — 문서 AI 청크 하나.
 *
 * @param offset 문서 전체에서 이 조각이 시작하는 위치(청크의 char_start). 겹치는 청크의 중복을 이 기준으로 없앤다
 * @param pageNo 쪽 번호(모르면 null)
 */
public record TextSegment(int offset, String text, Integer pageNo) {
}
