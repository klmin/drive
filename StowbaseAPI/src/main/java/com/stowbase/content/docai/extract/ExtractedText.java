package com.stowbase.content.docai.extract;

import java.util.List;

/**
 * 추출 결과.
 *
 * @param text       평문 본문
 * @param pageStarts i 번째 값 = (i+1) 페이지가 시작하는 글자 위치. 페이지 개념이 없는 형식은 빈 목록
 * @param truncated  글자 수 상한(write-limit)에 걸려 잘렸는지
 * @param unreadable 화면에는 보이는 글자를 대부분 잃어 본문이라 할 것이 없는지 — OCR 로 읽어야 쓸 수 있다
 * @param unreadablePages 글자가 그림·도형으로만 있어 OCR 로 읽을 쪽(1부터). unreadable 인데 비어 있으면 모든 쪽
 */
public record ExtractedText(
        String text, List<Integer> pageStarts, boolean truncated, boolean unreadable, List<Integer> unreadablePages) {

    /** PDF 의 줄 끝을 띄운 자리 — 줄이 바뀌며 끊긴 번호를 민감정보 탐지가 이어 볼 수 있게 공백과 구분한다 */
    public static final char LINE_END = '\u2028';

    public ExtractedText {
        pageStarts = List.copyOf(pageStarts);
        unreadablePages = List.copyOf(unreadablePages);
    }

    public ExtractedText(String text, List<Integer> pageStarts, boolean truncated) {
        this(text, pageStarts, truncated, false, List.of());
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

    /** 읽지 못한 쪽이 따로 있으면 일부만 읽은 것으로 남긴다 */
    public ExtractedText truncatedIf(boolean more) {
        return more && !truncated ? new ExtractedText(text, pageStarts, true, unreadable, unreadablePages) : this;
    }

    /** 글꼴에 유니코드 대응이 없어 쪽을 가리지 않고 글자를 잃었다 */
    public boolean brokenFont() {
        return unreadable && unreadablePages.isEmpty();
    }

    /** 보이는 글자를 다 읽지 못했다 */
    public boolean needsOcr() {
        return unreadable || !unreadablePages.isEmpty();
    }

    public boolean isBlank() {
        return text.isBlank();
    }
}
