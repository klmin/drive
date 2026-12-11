package com.thinkfree.drive.docai.qa;

public record AnswerResult(String answer, String model, int inputTokens, int outputTokens) {
}
