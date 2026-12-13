package com.thinkfree.drive.api.v1.assistant.request;

import com.thinkfree.drive.partition.PartitionKey;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

import java.util.List;

public record ConversationStartRequest(
        @Schema(title = "Question", description = "First question of the conversation (max length: drive.document.qa.max-question-length).",
                example = "이번 분기 영업 목표가 뭐야?")
        String question,
        @Schema(title = "Scope", description = "Files or folders to search in (folders include everything below). Empty: all files you can view. "
                                               + "Fixed for the conversation; you need view permission on each.")
        @Valid List<Scope> scope
) {

    public List<PartitionKey> scopeKeys() {
        return scope == null ? List.of() : scope.stream().map(s -> new PartitionKey(s.ss(), s.resourceSeq())).toList();
    }

    public record Scope(
            @Schema(title = "Shared by user seq (ss)", description = "Owner of the drive the resource is in, as in the file list.")
            @NotNull Integer ss,
            @Schema(title = "Resource seq")
            @NotNull Long resourceSeq
    ) {
    }
}
