package com.stowbase.docai.qa;

import com.stowbase.docai.llm.LlmUsage;

public record AnswerResult(String answer, String model, LlmUsage usage) {
}
