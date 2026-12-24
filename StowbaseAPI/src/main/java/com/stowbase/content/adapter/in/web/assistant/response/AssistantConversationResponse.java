package com.stowbase.content.adapter.in.web.assistant.response;

import com.stowbase.content.docai.assistant.AssistantViews.ScopeView;
import com.stowbase.content.docai.assistant.Conversation;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;

public record AssistantConversationResponse(
        Long conversationSeq,

        @Schema(title = "Title", description = "Beginning of the first question.")
        String title,

        @Schema(
                title = "Scope",
                description = "Files and folders the conversation searches in. Empty: all files you can view.")
        List<Scope> scope,

        int turnCount,
        Instant createdDate,
        Instant updatedDate) {

    public static AssistantConversationResponse from(Conversation conversation, List<ScopeView> scope) {
        return new AssistantConversationResponse(
                conversation.conversationSeq(),
                conversation.title(),
                scope.stream().map(Scope::from).toList(),
                conversation.turnCount(),
                conversation.createdAt(),
                conversation.updatedAt());
    }

    @Schema(name = "AssistantConversationScope") // 같은 이름의 record 와 스키마가 합쳐지지 않게
    public record Scope(
            int ss,
            long resourceSeq,

            @Schema(title = "Name", description = "Name when the conversation was created.")
            String name,

            boolean folder,

            @Schema(
                    title = "Available",
                    description = "False when you can no longer view it; it is left out of the search.")
            boolean available) {
        static Scope from(ScopeView view) {
            var item = view.item();
            return new Scope(item.ss(), item.resourceSeq(), item.name(), item.folder(), view.available());
        }
    }
}
