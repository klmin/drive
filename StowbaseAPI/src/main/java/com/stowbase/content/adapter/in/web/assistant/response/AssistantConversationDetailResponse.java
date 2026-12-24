package com.stowbase.content.adapter.in.web.assistant.response;

import com.stowbase.content.docai.assistant.AssistantViews.ConversationDetail;
import java.util.List;

public record AssistantConversationDetailResponse(
        AssistantConversationResponse conversation, List<AssistantTurnResponse> turns) {

    public static AssistantConversationDetailResponse from(ConversationDetail detail) {
        return new AssistantConversationDetailResponse(
                AssistantConversationResponse.from(detail.conversation(), detail.scope()),
                detail.turns().stream().map(AssistantTurnResponse::from).toList());
    }
}
