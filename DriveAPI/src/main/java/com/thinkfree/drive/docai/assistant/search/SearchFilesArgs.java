package com.thinkfree.drive.docai.assistant.search;

import com.thinkfree.drive.common.search.enums.FileType;
import com.thinkfree.drive.common.search.enums.SortOrder;
import com.thinkfree.drive.resource.enums.ResourceSortField;
import com.thinkfree.drive.resource.enums.ResourceType;
import org.springframework.ai.tool.annotation.ToolParam;
import tools.jackson.databind.JsonNode;

import java.util.Locale;

/**
 * searchFiles 도구 인자 — LLM 이 채운다(전부 선택). 스키마(설명·enum)는 이 record 에서 만든다.
 * 값은 믿지 않는다: 모르는 enum·형식이 틀린 값은 버리고, 해석·검증은 {@link CriteriaResolver} 가 한다.
 */
public record SearchFilesArgs(
        @ToolParam(required = false, description = "A short word or phrase expected in the file name or text, e.g. \"견적서\". "
                                                   + "Leave out filler such as 파일, 문서, 찾아줘, particles, and anything expressed by the other fields.")
        String keyword,
        @ToolParam(required = false, description = "DOCUMENT (word processor, text), SPREADSHEET (excel, csv), PRESENTATION (slides), PDF, IMAGE, NOTE.")
        FileType fileType,
        @ToolParam(required = false, description = "FOLDER only when the user looks for folders; FILE only when they say files explicitly.")
        ResourceType resourceType,
        @ToolParam(required = false, description = "Owner's person name or email as the user said it, without titles or honorifics "
                                                   + "(\"김철수 과장님\" -> \"김철수\"). Use ME when the user means their own files.")
        String owner,
        @ToolParam(required = false, description = "When the file was modified. Never compute dates for relative periods; pick the period. "
                                                   + "LAST_N_DAYS needs days. RANGE needs from and to (absolute periods such as a named month).")
        Period period,
        @ToolParam(required = false, description = "Number of days for LAST_N_DAYS, today included.")
        Integer days,
        @ToolParam(required = false, description = "RANGE start, yyyy-MM-dd. Without a year, use the most recent past occurrence.")
        String from,
        @ToolParam(required = false, description = "RANGE end, yyyy-MM-dd, inclusive.")
        String to,
        @ToolParam(required = false, description = "SIZE for largest/smallest, UPDATE for newest/oldest, NAME for alphabetical. Leave empty if not asked.")
        ResourceSortField sortBy,
        @ToolParam(required = false, description = "DESC for largest/newest, ASC for smallest/oldest.")
        SortOrder sortOrder
) {

    /** 도구 호출 인자(JSON) — 필드마다 따로 읽어 틀린 값 하나가 나머지를 버리지 않게 한다 */
    public static SearchFilesArgs from(JsonNode node) {
        return new SearchFilesArgs(text(node, "keyword"), constant(node, "fileType", FileType.class), constant(node, "resourceType", ResourceType.class),
                                   text(node, "owner"), constant(node, "period", Period.class), integer(node, "days"), text(node, "from"), text(node, "to"),
                                   constant(node, "sortBy", ResourceSortField.class), constant(node, "sortOrder", SortOrder.class));
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = node.path(field);
        if (!value.isString()) {
            return null;
        }
        String text = value.asString().strip();
        return text.isEmpty() ? null : text;
    }

    private static Integer integer(JsonNode node, String field) {
        JsonNode value = node.path(field);
        return value.isIntegralNumber() && value.canConvertToInt() ? value.asInt() : null;
    }

    private static <E extends Enum<E>> E constant(JsonNode node, String field, Class<E> type) {
        String text = text(node, field);
        if (text == null) {
            return null;
        }
        try {
            return Enum.valueOf(type, text.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
