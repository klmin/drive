package com.stowbase.content.adapter.in.web.assistant.response;

import com.stowbase.content.docai.assistant.AssistantViews.Started;

public record AssistantStartResponse(AssistantConversationResponse conversation, AssistantTurnResponse turn) {

    public static AssistantStartResponse from(Started started) {
        return new AssistantStartResponse(
                AssistantConversationResponse.from(started.conversation(), started.scope()),
                AssistantTurnResponse.from(started.turn()));
    }
}
