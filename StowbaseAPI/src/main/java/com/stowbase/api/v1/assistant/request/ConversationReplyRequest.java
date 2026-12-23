package com.stowbase.api.v1.assistant.request;

import com.stowbase.docai.assistant.search.FileSearchCriteria;
import io.swagger.v3.oas.annotations.media.Schema;

public record ConversationReplyRequest(
        @Schema(
                title = "Question",
                description =
                        "Follow-up question. Earlier turns are used to understand references such as \"that file\".",
                example = "그거 마감일은 언제야?")
        String question,

        @Schema(
                title = "Criteria",
                description =
                        "Search directly with these conditions instead of a question (editing a previous turn's chips).")
        SearchCriteriaRequest criteria) {

    public FileSearchCriteria searchCriteria() {
        return criteria == null ? null : criteria.toCriteria();
    }
}
