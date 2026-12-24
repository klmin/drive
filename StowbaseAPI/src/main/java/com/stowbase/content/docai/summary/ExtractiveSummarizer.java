package com.stowbase.content.docai.summary;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * 외부 호출 없는 발췌 요약 — 앞쪽 문장 몇 개. 임베딩 제공자가 hash 일 때(개발·부하 측정) 요약 경로를 LLM 없이 시험하는 용도다.
 * 품질을 기대하는 구현이 아니다.
 */
public class ExtractiveSummarizer implements DocumentSummarizer {

    public static final String MODEL = "local-extractive";
    private static final Pattern SENTENCE_END = Pattern.compile("(?<=[.!?。])\\s+|\\n+");
    private static final int MAX_SENTENCES = 5;
    private static final int MAX_CHARS = 600;

    @Override
    public SummaryResult summarize(String fileName, List<String> chunks) {
        String text = chunks.isEmpty() ? "" : chunks.getFirst();
        List<String> picked = new ArrayList<>();
        int length = 0;
        for (String sentence : SENTENCE_END.split(text)) {
            String s = sentence.strip();
            if (s.isEmpty()) {
                continue;
            }
            if (picked.size() == MAX_SENTENCES || length + s.length() > MAX_CHARS) {
                break;
            }
            picked.add(s);
            length += s.length();
        }
        return new SummaryResult(
                String.join("\n", picked.stream().map(s -> "- " + s).toList()), MODEL, 0, 0);
    }

    @Override
    public String promptVersion() {
        return "extractive-v1";
    }
}
