package com.thinkfree.drive.api.v1.assistant.response;

import com.thinkfree.drive.docai.assistant.AssistantViews.SourceView;
import com.thinkfree.drive.docai.assistant.AssistantViews.TurnView;
import com.thinkfree.drive.docai.qa.QaStatus;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;
import java.util.List;

public record AssistantTurnResponse(
        Long turnSeq,
        @Schema(title = "Question", description = "What the user asked.")
        String question,
        @Schema(title = "Search question", description = "Question used for the search: a follow-up rewritten as a standalone question, otherwise the question itself.")
        String searchQuestion,
        @Schema(title = "Status", description = "ANSWERED: answer with sources. NO_SOURCES: nothing relevant in files you can view (no AI answer). "
                                                + "SCOPE_UNAVAILABLE: you can no longer view any file or folder in the conversation scope.")
        QaStatus status,
        @Schema(title = "Answer", description = "Plain text. Citations look like [1] and refer to sources[].no.")
        String answer,
        List<Source> sources,
        Instant createdDate
) {

    public static AssistantTurnResponse from(TurnView view) {
        var turn = view.turn();
        return new AssistantTurnResponse(turn.turnSeq(), turn.question(), turn.searchQuestion(), turn.status(), turn.answer(),
                                         view.sources().stream().map(Source::from).toList(), turn.createdAt());
    }

    public record Source(
            @Schema(title = "Citation number", description = "Matches [n] in the answer.")
            int no,
            long resourceSeq,
            @Schema(title = "Shared by user seq (ss)", description = "Pass as ss when opening the file.")
            int ss,
            @Schema(title = "File name", description = "Null when available is false.")
            String name,
            Integer pageNo,
            @Schema(title = "Snippet", description = "Beginning of the source text. Null when available is false.")
            String snippet,
            @Schema(title = "Available", description = "False when you can no longer view the file (unshared or deleted since the answer).")
            boolean available
    ) {
        static Source from(SourceView s) {
            return new Source(s.no(), s.resourceSeq(), s.ss(), s.name(), s.pageNo(), s.snippet(), s.available());
        }
    }
}
