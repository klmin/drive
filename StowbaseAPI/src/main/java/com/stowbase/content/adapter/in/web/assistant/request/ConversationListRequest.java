package com.stowbase.content.adapter.in.web.assistant.request;

import com.stowbase.content.docai.assistant.ConversationCursor;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;

public record ConversationListRequest(
        @Schema(title = "Page size", description = "1–50, default 20.")
        Integer size,

        @Schema(title = "Cursor", description = "nextCursor of the previous page.")
        Long cursor,

        @Schema(title = "Cursor value", description = "nextCursorValue of the previous page (ISO-8601 instant).")
        Instant cursorValue) {

    private static final int DEFAULT_SIZE = 20;
    private static final int MAX_SIZE = 50;

    public int pageSize() {
        return size == null ? DEFAULT_SIZE : Math.clamp(size, 1, MAX_SIZE);
    }

    public ConversationCursor toCursor() {
        return cursor == null || cursorValue == null ? null : new ConversationCursor(cursorValue, cursor);
    }
}
