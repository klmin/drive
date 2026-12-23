package com.thinkfree.drive.docai.assistant.search;

import com.thinkfree.drive.common.search.enums.FileType;
import com.thinkfree.drive.common.search.enums.SortOrder;
import com.thinkfree.drive.resource.enums.ResourceSortField;
import com.thinkfree.drive.resource.enums.ResourceType;
import java.util.Arrays;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.ai.tool.annotation.ToolParam;
import tools.jackson.databind.JsonNode;

/**
 * searchFiles 도구 인자 — LLM 이 채운다(전부 선택). 스키마(설명·enum)는 이 record 에서 만든다.
 * 값은 믿지 않는다: 모르는 enum·형식이 틀린 값은 버리고, 해석·검증은 {@link CriteriaResolver} 가 한다.
 */
public record SearchFilesArgs(
        @ToolParam(
                required = false,
                description = "A short word or phrase expected in the file name or text, e.g. \"견적서\". "
                        + "Leave out filler such as 파일, 문서, 찾아줘, particles, and anything expressed by the other fields "
                        + "(file types or extensions such as pdf, csv, 엑셀; owners; dates).")
        String keyword,

        @ToolParam(
                required = false,
                description =
                        "Only when the user names a type or extension: DOCUMENT (word, 한글, txt), SPREADSHEET (excel, csv), "
                                + "PRESENTATION (slides, 발표자료), PDF, IMAGE (photos, 사진), NOTE. "
                                + "Never infer it from the subject: 보고서, 계약서, 기획서, 회의록, 자료 have no type.")
        FileType fileType,

        @ToolParam(
                required = false,
                description = "Usually empty. FOLDER when the user looks for folders. "
                        + "FILE only when the user explicitly excludes folders.")
        ResourceType resourceType,

        @ToolParam(
                required = false,
                description = "The owner, a person: name or email as the user said it, without titles or honorifics "
                        + "(\"김철수 과장님\" -> \"김철수\"). Use ME when the user means their own files. "
                        + "Team or department names (영업팀) are keywords, not owners.")
        String owner,

        @ToolParam(
                required = false,
                description =
                        "When the file was modified, only if the user gave a time. Never compute dates for relative periods; "
                                + "pick the period. LAST_N_DAYS needs days. RANGE needs from and to: named months, quarters "
                                + "(작년 4분기 -> RANGE of October to December last year) and explicit dates. "
                                + "\"최근\" or \"recent\" without a number is not a period: use sortBy UPDATE instead.")
        Period period,

        @ToolParam(required = false, description = "Number of days for LAST_N_DAYS, today included.")
        Integer days,

        @ToolParam(
                required = false,
                description = "RANGE start, yyyy-MM-dd. Without a year, use the most recent past occurrence.")
        String from,

        @ToolParam(required = false, description = "RANGE end, yyyy-MM-dd, inclusive.")
        String to,

        @ToolParam(
                required = false,
                description = "SIZE for largest/smallest, UPDATE for newest/oldest/recent, NAME for alphabetical. "
                        + "Leave empty if not asked.")
        ResourceSortField sortBy,

        @ToolParam(required = false, description = "DESC for largest/newest, ASC for smallest/oldest.")
        SortOrder sortOrder,

        @ToolParam(
                required = false,
                description = "true when the user narrows or changes the previous file search (그중에, 거기서, 대신): "
                        + "the previous conditions are kept and the fields given here replace them.")
        boolean refinePrevious) {

    /** 새 검색(직전 조건과 무관) */
    public SearchFilesArgs(
            String keyword,
            FileType fileType,
            ResourceType resourceType,
            String owner,
            Period period,
            Integer days,
            String from,
            String to,
            ResourceSortField sortBy,
            SortOrder sortOrder) {
        this(keyword, fileType, resourceType, owner, period, days, from, to, sortBy, sortOrder, false);
    }

    private static final Set<String> EXTENSIONS = Arrays.stream(FileType.values())
            .flatMap(t -> t.getExtensions().stream())
            .collect(Collectors.toSet());

    /**
     * 모델이 자주 하는 실수를 결정적으로 바로잡은 인자(route-eval 실측, docs/design/ai-assistant-nl-search.md §8):
     * <ul>
     *   <li>period 를 비우고 days 나 날짜만 채운다 → days 면 LAST_N_DAYS, from·to 면 RANGE</li>
     *   <li>말하지 않은 "파일만"(FILE)을 붙여 폴더를 뺀다 → FOLDER 만 받는다</li>
     *   <li>확장자를 키워드로도 넣는다("csv") → 형식 필터와 겹치므로 버린다</li>
     * </ul>
     */
    public SearchFilesArgs normalized() {
        Period impliedPeriod = period != null
                ? period
                : days != null ? Period.LAST_N_DAYS : from != null || to != null ? Period.RANGE : null;
        return new SearchFilesArgs(
                keyword != null && EXTENSIONS.contains(keyword.toLowerCase(Locale.ROOT)) ? null : keyword,
                fileType,
                resourceType == ResourceType.FOLDER ? resourceType : null,
                owner,
                impliedPeriod,
                days,
                from,
                to,
                sortBy,
                sortOrder,
                refinePrevious);
    }

    /** 도구 호출 인자(JSON) — 필드마다 따로 읽어 틀린 값 하나가 나머지를 버리지 않게 한다 */
    public static SearchFilesArgs from(JsonNode node) {
        return new SearchFilesArgs(
                text(node, "keyword"),
                constant(node, "fileType", FileType.class),
                constant(node, "resourceType", ResourceType.class),
                text(node, "owner"),
                constant(node, "period", Period.class),
                integer(node, "days"),
                text(node, "from"),
                text(node, "to"),
                constant(node, "sortBy", ResourceSortField.class),
                constant(node, "sortOrder", SortOrder.class),
                node.path("refinePrevious").isBoolean()
                        && node.path("refinePrevious").booleanValue());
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
