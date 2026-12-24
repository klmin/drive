package com.stowbase.content.adapter.in.web.assistant.response;

import com.stowbase.content.docai.assistant.Conversation;
import java.time.Instant;

/** 대화 목록 한 줄 */
public record AssistantConversationSummaryResponse(
        Long conversationSeq, String title, boolean scoped, int turnCount, Instant updatedDate) {

    public static AssistantConversationSummaryResponse from(Conversation c) {
        return new AssistantConversationSummaryResponse(
                c.conversationSeq(), c.title(), !c.scope().isEmpty(), c.turnCount(), c.updatedAt());
    }
}
