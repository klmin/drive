package com.stowbase.content.adapter.in.web.documentai.response;

import com.stowbase.content.docai.qa.QaAnswer;
import com.stowbase.content.docai.qa.QaSource;
import com.stowbase.content.docai.qa.QaStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

public record DocumentAnswerResponse(
        @Schema(
                title = "Status",
                description =
                        "ANSWERED: answer with sources. NO_SOURCES: nothing relevant was found in files the user can view (no AI call was made).")
        QaStatus status,

        @Schema(title = "Answer", description = "Plain text. Citations look like [1] and refer to sources[].no.")
        String answer,

        @Schema(title = "Model", description = "Model that produced the answer.")
        String model,

        List<Source> sources) {

    public static DocumentAnswerResponse from(QaAnswer answer) {
        return new DocumentAnswerResponse(
                answer.status(),
                answer.answer(),
                answer.model(),
                answer.sources().stream().map(Source::from).toList());
    }

    public record Source(
            @Schema(title = "Citation number", description = "Matches [n] in the answer.")
            int no,

            @Schema(title = "Resource seq") long resourceSeq,

            @Schema(
                    title = "Shared by user seq (ss)",
                    description = "Owner of the stowbase the file is in. Pass as ss when opening the file.")
            int ss,

            @Schema(title = "File name") String name,

            @Schema(title = "Page number", description = "Page of the source text, when the format has pages (PDF).")
            Integer pageNo,

            @Schema(title = "Snippet", description = "Beginning of the source text.")
            String snippet) {
        static Source from(QaSource source) {
            return new Source(
                    source.no(),
                    source.resourceSeq(),
                    source.driveUserSeq(),
                    source.name(),
                    source.pageNo(),
                    source.snippet());
        }
    }
}
