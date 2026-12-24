package com.stowbase.content.docai.assistant;

import com.stowbase.drive.partition.PartitionKey;
import java.time.Instant;
import java.util.List;

/** tb_ai_conversation 한 행 */
public record Conversation(
        long conversationSeq,
        int userSeq,
        Integer tenantSeq,
        String title,
        List<ScopeItem> scope,
        int turnCount,
        Instant createdAt,
        Instant updatedAt) {

    public Conversation {
        scope = List.copyOf(scope);
    }

    public List<PartitionKey> scopeKeys() {
        return scope.stream().map(ScopeItem::key).toList();
    }
}
