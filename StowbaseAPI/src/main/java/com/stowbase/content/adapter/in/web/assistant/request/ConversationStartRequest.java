package com.stowbase.content.adapter.in.web.assistant.request;

import com.stowbase.content.docai.assistant.search.FileSearchCriteria;
import com.stowbase.drive.partition.PartitionKey;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.List;

public record ConversationStartRequest(
        @Schema(
                title = "Question",
                description =
                        "First question or request, e.g. to find files (max length: stowbase.document.qa.max-question-length). "
                                + "Optional with criteria.",
                example = "이번 분기 영업 목표가 뭐야?")
        String question,

        @Schema(
                title = "Scope",
                description =
                        "Files or folders to search in (folders include everything below). Empty: all files you can view. "
                                + "Fixed for the conversation; you need view permission on each.")
        @Valid
        List<Scope> scope,

        @Schema(
                title = "Criteria",
                description =
                        "Search directly with these conditions instead of a question (editing a previous turn's chips). "
                                + "Needs stowbase.document.assistant.search.enabled.")
        SearchCriteriaRequest criteria) {

    public FileSearchCriteria searchCriteria() {
        return criteria == null ? null : criteria.toCriteria();
    }

    public List<PartitionKey> scopeKeys() {
        return scope == null
                ? List.of()
                : scope.stream()
                        .map(s -> new PartitionKey(s.ss(), s.resourceSeq()))
                        .toList();
    }

    public record Scope(
            @Schema(
                    title = "Shared by user seq (ss)",
                    description = "Owner of the stowbase the resource is in, as in the file list.")
            @NotNull
            Integer ss,

            @Schema(title = "Resource seq") @NotNull Long resourceSeq) {}
}
