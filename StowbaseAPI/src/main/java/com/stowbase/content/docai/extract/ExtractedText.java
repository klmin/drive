package com.stowbase.content.docai.extract;

import java.util.List;

/**
 * 추출 결과.
 *
 * @param text       평문 본문
 * @param pageStarts i 번째 값 = (i+1) 페이지가 시작하는 글자 위치. 페이지 개념이 없는 형식은 빈 목록
 * @param truncated  글자 수 상한(write-limit)에 걸려 잘렸는지
 * @param unreadable 글꼴에 유니코드 대응이 없어 글자를 대부분 잃었는지 — 화면에는 보이므로 OCR 로 읽는다
 */
public record ExtractedText(String text, List<Integer> pageStarts, boolean truncated, boolean unreadable) {

    /** PDF 의 줄 끝을 띄운 자리 — 줄이 바뀌며 끊긴 번호를 민감정보 탐지가 이어 볼 수 있게 공백과 구분한다 */
    public static final char LINE_END = '\u2028';

    public ExtractedText {
        pageStarts = List.copyOf(pageStarts);
    }

    public ExtractedText(String text, List<Integer> pageStarts, boolean truncated) {
        this(text, pageStarts, truncated, false);
    }

    public static ExtractedText plain(String text, boolean truncated) {
        return new ExtractedText(text, List.of(), truncated);
    }

    /** 글자 위치의 페이지(1부터) — 페이지 정보가 없으면 null */
    public Integer pageAt(int charIndex) {
        if (pageStarts.isEmpty()) {
            return null;
        }
        int page = 0;
        while (page + 1 < pageStarts.size() && pageStarts.get(page + 1) <= charIndex) {
            page++;
        }
        return page + 1;
    }

    public boolean isBlank() {
        return text.isBlank();
    }
}
