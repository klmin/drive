package com.thinkfree.drive.api.v1.documentai.request;

import io.swagger.v3.oas.annotations.media.Schema;

public record DocumentQuestionRequest(
        @Schema(title = "Question", description = "Natural-language question about files the user can view (max length: drive.document.qa.max-question-length).",
                example = "3분기 매출이 얼마나 늘었어?")
        String question
) {
}
