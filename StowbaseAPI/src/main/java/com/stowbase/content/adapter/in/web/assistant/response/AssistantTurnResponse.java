package com.stowbase.content.adapter.in.web.assistant.response;

import com.stowbase.common.search.enums.SortOrder;
import com.stowbase.content.docai.assistant.AssistantViews.FileView;
import com.stowbase.content.docai.assistant.AssistantViews.SourceView;
import com.stowbase.content.docai.assistant.AssistantViews.TurnView;
import com.stowbase.content.docai.assistant.search.FileSearchCriteria;
import com.stowbase.content.docai.assistant.search.Period;
import com.stowbase.content.docai.qa.QaStatus;
import com.stowbase.drive.resource.enums.FileType;
import com.stowbase.drive.resource.enums.ResourceSortField;
import com.stowbase.drive.resource.enums.ResourceType;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public record AssistantTurnResponse(
        Long turnSeq,

        @Schema(
                title = "Question",
                description = "What the user asked. Empty for a search re-run from edited criteria chips.")
        String question,

        @Schema(
                title = "Search question",
                description =
                        "Question used for the search: a follow-up rewritten as a standalone question, otherwise the question itself.")
        String searchQuestion,

        @Schema(
                title = "Status",
                description =
                        "ANSWERED: answer with sources. NO_SOURCES: nothing relevant in files you can view (no AI answer). "
                                + "SCOPE_UNAVAILABLE: you can no longer view any file or folder in the conversation scope. "
                                + "FILES: a file search — see criteria and files.")
        QaStatus status,

        @Schema(title = "Answer", description = "Plain text. Citations look like [1] and refer to sources[].no.")
        String answer,

        List<Source> sources,

        @Schema(
                title = "Criteria",
                description =
                        "FILES only: the conditions understood from the request, shown as removable chips. Null otherwise.")
        Criteria criteria,

        @Schema(
                title = "Files",
                description =
                        "FILES only: first page of results (most recently modified first unless asked otherwise).")
        List<File> files,

        Instant createdDate) {

    public static AssistantTurnResponse from(TurnView view) {
        var turn = view.turn();
        return new AssistantTurnResponse(
                turn.turnSeq(),
                turn.question(),
                turn.searchQuestion(),
                turn.status(),
                turn.answer(),
                view.sources().stream().map(Source::from).toList(),
                Criteria.from(turn.criteria()),
                view.files().stream().map(File::from).toList(),
                turn.createdAt());
    }

    public record Criteria(
            String keyword,
            FileType fileType,
            ResourceType resourceType,

            @Schema(description = "Owner as the user said it. With empty owners: no user matched (no results).")
            String ownerQuery,

            @Schema(description = "Users in your organization matching ownerQuery (several for the same name).")
            List<Owner> owners,

            @Schema(description = "How the period was said (TODAY, LAST_MONTH, ...). from/to are the actual dates.")
            Period period,

            @Schema(description = "Modified from, inclusive.")
            LocalDate from,

            @Schema(description = "Modified to, inclusive.") LocalDate to,
            ResourceSortField sortBy,
            SortOrder sortOrder) {
        static Criteria from(FileSearchCriteria c) {
            return c == null
                    ? null
                    : new Criteria(
                            c.keyword(),
                            c.fileType(),
                            c.resourceType(),
                            c.ownerQuery(),
                            c.owners().stream()
                                    .map(o -> new Owner(o.userId(), o.name()))
                                    .toList(),
                            c.period(),
                            c.from(),
                            c.to(),
                            c.sortBy(),
                            c.sortOrder());
        }

        public record Owner(String userId, String name) {}
    }

    public record File(
            @Schema(title = "Shared by user seq (ss)", description = "Pass as ss when opening the file.")
            int ss,

            long resourceSeq,
            ResourceType resourceType,

            @Schema(description = "Null when available is false.")
            String name,

            String ext,
            String ownerName,
            Long sizeByte,
            Instant updateDate,

            @Schema(
                    description =
                            "Matched part of the text (HTML-escaped, matches in <em>). Null when the name matched or available is false.")
            String contentHighlight,

            @Schema(description = "False when you can no longer view it (unshared or deleted since the search).")
            boolean available) {
        static File from(FileView view) {
            var h = view.hit();
            return new File(
                    h.ss(),
                    h.resourceSeq(),
                    h.resourceType(),
                    h.name(),
                    h.ext(),
                    h.ownerName(),
                    h.sizeByte(),
                    h.updateDate(),
                    h.contentHighlight(),
                    view.available());
        }
    }

    @Schema(name = "AssistantTurnSource") // 같은 이름의 record 와 스키마가 합쳐지지 않게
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

            @Schema(
                    title = "Available",
                    description = "False when you can no longer view the file (unshared or deleted since the answer).")
            boolean available) {
        static Source from(SourceView s) {
            return new Source(s.no(), s.resourceSeq(), s.ss(), s.name(), s.pageNo(), s.snippet(), s.available());
        }
    }
}
