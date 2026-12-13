package com.thinkfree.drive.docai.qa;

import com.thinkfree.drive.docai.llm.LlmUsage;

import java.util.List;
import java.util.stream.Collectors;

/**
 * 외부 호출 없는 답변(hash 제공자 — 개발·부하 측정용). 생성하지 않고 상위 근거의 앞부분을 인용해 보여 준다.
 */
public class ExtractiveAnswerer implements DocumentAnswerer {

    static final String MODEL = "local-extractive";
    private static final int QUOTES = 3;
    private static final int QUOTE_CHARS = 200;

    @Override
    public AnswerResult answer(String question, List<QaTurn> history, List<Evidence> evidences) {
        String answer = evidences.stream()
                                 .limit(QUOTES)
                                 .map(e -> "- " + quote(e.content()) + " [" + e.no() + "]")
                                 .collect(Collectors.joining("\n"));
        return new AnswerResult(answer, MODEL, LlmUsage.NONE);
    }

    private static String quote(String content) {
        String flat = content.replaceAll("\\s+", " ").strip();
        return flat.length() <= QUOTE_CHARS ? flat : flat.substring(0, QUOTE_CHARS) + "…";
    }
}
