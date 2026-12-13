package com.thinkfree.drive.api.v1.assistant.request;

import io.swagger.v3.oas.annotations.media.Schema;

public record ConversationReplyRequest(
        @Schema(title = "Question", description = "Follow-up question. Earlier turns are used to understand references such as \"that file\".",
                example = "그거 마감일은 언제야?")
        String question
) {
}
