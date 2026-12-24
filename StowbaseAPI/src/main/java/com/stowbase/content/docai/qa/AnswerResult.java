package com.stowbase.content.docai.qa;

import com.stowbase.content.docai.llm.LlmUsage;

public record AnswerResult(String answer, String model, LlmUsage usage) {}
