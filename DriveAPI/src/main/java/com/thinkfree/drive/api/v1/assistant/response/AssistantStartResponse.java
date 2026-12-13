package com.thinkfree.drive.api.v1.assistant.response;

import com.thinkfree.drive.docai.assistant.AssistantViews.Started;

public record AssistantStartResponse(AssistantConversationResponse conversation, AssistantTurnResponse turn) {

    public static AssistantStartResponse from(Started started) {
        return new AssistantStartResponse(AssistantConversationResponse.from(started.conversation(), started.scope()), AssistantTurnResponse.from(started.turn()));
    }
}
