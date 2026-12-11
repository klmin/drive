package com.thinkfree.drive.docai.extract;

import com.thinkfree.drive.docai.config.DocumentAiProperty;

import java.util.ArrayList;
import java.util.List;

/**
 * 본문을 토큰 예산(size) 크기의 청크로 자르고, 앞 청크 끝 overlap 토큰을 다음 청크 앞에 겹친다(문맥이 경계에서 끊기지 않게).
 * 자르는 위치는 예산 안에서 가장 늦은 문단 → 줄 → 문장 → 공백 경계로 당긴다(창의 뒤쪽 절반 안에 있을 때만, 없으면 예산 위치에서 자른다).
 */
public class Chunker {

    private static final String[] BOUNDARIES = {"\n\n", "\n", ". ", "。", "? ", "! ", " "};

    private final int sizeTokens;
    private final int overlapTokens;

    public Chunker(int sizeTokens, int overlapTokens) {
        if (sizeTokens <= 0 || overlapTokens < 0 || overlapTokens >= sizeTokens) {
            throw new IllegalArgumentException("0 <= overlap < size required: size=" + sizeTokens + ", overlap=" + overlapTokens);
        }
        this.sizeTokens = sizeTokens;
        this.overlapTokens = overlapTokens;
    }

    public static Chunker of(DocumentAiProperty.Chunk chunk) {
        return new Chunker(chunk.sizeTokens(), chunk.overlapTokens());
    }

    public List<DocumentChunk> split(ExtractedText extracted) {
        String text = extracted.text();
        List<DocumentChunk> chunks = new ArrayList<>();
        int start = skipWhitespace(text, 0);
        while (start < text.length()) {
            int limit = advance(text, start, sizeTokens);
            int end = limit >= text.length() ? text.length() : snapBack(text, start, limit);
            String content = text.substring(start, end).strip();
            if (!content.isEmpty()) {
                chunks.add(new DocumentChunk(chunks.size(), content, start, end, extracted.pageAt(start), TokenEstimator.estimate(content)));
            }
            if (end >= text.length()) {
                break;
            }
            int next = skipWhitespace(text, overlapStart(text, start, end));
            start = next > start ? next : end;   // 진행 보장
        }
        return chunks;
    }

    /** from 에서 예산(tokens)을 다 쓰는 위치(미포함) */
    private static int advance(String text, int from, int tokens) {
        long budget = tokens * 4L;
        int i = from;
        while (i < text.length()) {
            budget -= TokenEstimator.quarterTokens(text.charAt(i));
            if (budget < 0) {
                break;
            }
            i++;
        }
        return i;
    }

    /** [start, limit) 안에서 가장 늦은 경계 뒤 위치 — 창의 뒤쪽 절반 안에서만 찾는다 */
    private static int snapBack(String text, int start, int limit) {
        int floor = start + (limit - start) / 2;
        for (String boundary : BOUNDARIES) {
            int at = text.lastIndexOf(boundary, limit - boundary.length());
            if (at >= floor) {
                return at + boundary.length();
            }
        }
        return limit;
    }

    /** end 에서 거꾸로 overlap 토큰만큼 물러난 위치 — 단어 중간이면 다음 공백 뒤로 */
    private int overlapStart(String text, int start, int end) {
        if (overlapTokens == 0) {
            return end;
        }
        long budget = overlapTokens * 4L;
        int i = end;
        while (i > start && budget >= 0) {
            budget -= TokenEstimator.quarterTokens(text.charAt(i - 1));
            i--;
        }
        int space = text.indexOf(' ', i);
        return space >= 0 && space < end ? space + 1 : i;
    }

    private static int skipWhitespace(String text, int from) {
        int i = from;
        while (i < text.length() && Character.isWhitespace(text.charAt(i))) {
            i++;
        }
        return i;
    }
}
