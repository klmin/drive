package com.thinkfree.drive.docai.qa;

import com.thinkfree.drive.docai.llm.LlmUsage;

public record AnswerResult(String answer, String model, LlmUsage usage) {
}
