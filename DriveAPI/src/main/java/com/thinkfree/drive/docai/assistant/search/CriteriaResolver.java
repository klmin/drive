package com.thinkfree.drive.docai.assistant.search;

import com.thinkfree.drive.common.search.enums.SortOrder;
import com.thinkfree.drive.docai.assistant.search.FileSearchCriteria.Owner;
import com.thinkfree.drive.global.time.DriveTime;
import com.thinkfree.drive.resource.enums.ResourceSortField;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.time.temporal.TemporalAdjusters;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/**
 * 검색 조건 해석(ai-assistant-nl-search.md §2) — LLM 이 만든 인자, 또는 화면이 칩을 지우고 보낸 조건을 검색할 수 있는 값으로 바꾼다.
 * <p>
 * 결정적이다: 기간은 오늘({@code drive.time-zone})에서 계산하고, 소유자는 같은 테넌트에서 찾는다. 틀린 값은 버리고 검색은 계속한다.
 */
public class CriteriaResolver {

    static final int MAX_KEYWORD_CHARS = 100;
    static final int MAX_OWNER_CHARS = 50;
    static final int MAX_DAYS = 3650;
    private static final Set<String> SELF = Set.of("ME", "나", "내", "저", "제");

    private final AssistantUserDirectory directory;
    private final int maxOwners;
    private final Clock clock;

    public CriteriaResolver(AssistantUserDirectory directory, int maxOwners, Clock clock) {
        this.directory = directory;
        this.maxOwners = maxOwners;
        this.clock = clock;
    }

    /** LLM 이 만든 인자 */
    public FileSearchCriteria resolve(int requestUserSeq, Integer tenantSeq, SearchFilesArgs args) {
        args = args.normalized();
        Period period = args.period();
        LocalDate[] range = dateRange(args, today());

        String ownerQuery = clip(args.owner(), MAX_OWNER_CHARS);
        List<Owner> owners = ownerQuery == null
                ? List.of()
                : SELF.contains(ownerQuery.toUpperCase(Locale.ROOT))
                        ? directory.find(requestUserSeq).stream().toList()
                        : directory.findByName(tenantSeq, ownerQuery, maxOwners);

        return new FileSearchCriteria(
                clip(args.keyword(), MAX_KEYWORD_CHARS),
                args.fileType(),
                args.resourceType(),
                ownerQuery,
                owners,
                range == null ? null : period,
                range == null ? null : range[0],
                range == null ? null : range[1],
                sortBy(args.sortBy()),
                sortOrder(args.sortBy(), args.sortOrder()));
    }

    /** 칩을 지우고 보낸 조건 — 화면 값은 믿지 않는다. 소유자는 ID 로 테넌트를 다시 확인하고, 날짜는 다시 검증한다 */
    public FileSearchCriteria revalidate(Integer tenantSeq, FileSearchCriteria input) {
        List<String> ids = input.owners().stream()
                .map(Owner::userId)
                .filter(id -> id != null && !id.isBlank())
                .distinct()
                .limit(maxOwners)
                .toList();
        List<Owner> owners = directory.findByUserIds(tenantSeq, ids);
        // 모르는 ID(다른 테넌트·지어낸 값)만 왔으면 조건을 빼지 않고 "일치 없음" 으로 남긴다 — 검색이 넓어지지 않게
        String ownerQuery = Optional.ofNullable(clip(input.ownerQuery(), MAX_OWNER_CHARS))
                .orElse(ids.isEmpty() ? null : clip(ids.getFirst(), MAX_OWNER_CHARS));
        LocalDate[] range = input.from() == null || input.to() == null
                ? null
                : range(Period.RANGE, null, input.from(), input.to(), today());
        return new FileSearchCriteria(
                clip(input.keyword(), MAX_KEYWORD_CHARS),
                input.fileType(),
                input.resourceType(),
                ownerQuery,
                owners,
                range == null ? null : input.period(),
                range == null ? null : range[0],
                range == null ? null : range[1],
                sortBy(input.sortBy()),
                sortOrder(input.sortBy(), input.sortOrder()));
    }

    /**
     * 이어 찾기("그중에 PDF만") — 직전 찾기 조건에 이번에 말한 조건만 덮어쓴다(docs/design/ai-assistant-nl-search.md §4).
     * 직전 조건은 저장된 턴에서 읽은 값이지만 다시 검증한다(소유자는 테넌트 재확인, 날짜 재검증). 조건을 빼는 건 칩으로 한다.
     */
    public FileSearchCriteria refine(
            int requestUserSeq, Integer tenantSeq, FileSearchCriteria previous, SearchFilesArgs args) {
        FileSearchCriteria base = revalidate(tenantSeq, previous);
        FileSearchCriteria change = resolve(requestUserSeq, tenantSeq, args);
        SearchFilesArgs said = args.normalized();
        boolean owner = change.ownerQuery() != null;
        boolean period = change.from() != null;
        ResourceSortField sortBy = said.sortBy() != null ? change.sortBy() : base.sortBy();
        SortOrder sortOrder = said.sortBy() != null
                ? change.sortOrder()
                : said.sortOrder() != null ? said.sortOrder() : base.sortOrder();
        return new FileSearchCriteria(
                or(change.keyword(), base.keyword()),
                or(change.fileType(), base.fileType()),
                or(change.resourceType(), base.resourceType()),
                owner ? change.ownerQuery() : base.ownerQuery(),
                owner ? change.owners() : base.owners(),
                period ? change.period() : base.period(),
                period ? change.from() : base.from(),
                period ? change.to() : base.to(),
                sortBy,
                sortOrder);
    }

    private static <T> T or(T value, T fallback) {
        return value != null ? value : fallback;
    }

    /** 인자가 뜻하는 수정일 범위 [시작, 끝] — 기간이 없거나 해석할 수 없으면 null. normalized() 한 인자를 받는다 */
    public static LocalDate[] dateRange(SearchFilesArgs args, LocalDate today) {
        return args.period() == null
                ? null
                : range(args.period(), args.days(), parse(args.from()), parse(args.to()), today);
    }

    /** [시작, 끝] 둘 다 포함, 미래는 오늘로 자른다 — 해석할 수 없으면 null */
    static LocalDate[] range(Period period, Integer days, LocalDate from, LocalDate to, LocalDate today) {
        LocalDate monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        LocalDate[] range = switch (period) {
            case TODAY -> new LocalDate[] {today, today};
            case YESTERDAY -> new LocalDate[] {today.minusDays(1), today.minusDays(1)};
            case THIS_WEEK -> new LocalDate[] {monday, today};
            case LAST_WEEK -> new LocalDate[] {monday.minusWeeks(1), monday.minusDays(1)};
            case THIS_MONTH -> new LocalDate[] {today.withDayOfMonth(1), today};
            case LAST_MONTH -> {
                LocalDate first = today.withDayOfMonth(1).minusMonths(1);
                yield new LocalDate[] {first, first.with(TemporalAdjusters.lastDayOfMonth())};
            }
            case THIS_YEAR -> new LocalDate[] {today.withDayOfYear(1), today};
            case LAST_YEAR ->
                new LocalDate[] {
                    today.minusYears(1).withDayOfYear(1), today.withDayOfYear(1).minusDays(1)
                };
            case LAST_N_DAYS ->
                days == null || days < 1 || days > MAX_DAYS
                        ? null
                        : new LocalDate[] {today.minusDays(days - 1L), today};
            case RANGE -> from == null ? null : new LocalDate[] {from, to == null ? today : to};
        };
        if (range == null || range[0].isAfter(today) || range[0].isAfter(range[1])) {
            return null;
        }
        return range[1].isAfter(today) ? new LocalDate[] {range[0], today} : range;
    }

    /** 말하지 않았으면 최근 수정 순 — "찾아줘" 는 보통 최근 것을 찾는 말이다 */
    static ResourceSortField sortBy(ResourceSortField sortBy) {
        return sortBy == null ? ResourceSortField.UPDATE : sortBy;
    }

    /** 방향만 빠졌으면 크기·날짜는 큰·최근 것부터, 이름은 가나다 순 */
    static SortOrder sortOrder(ResourceSortField sortBy, SortOrder sortOrder) {
        if (sortOrder != null) {
            return sortOrder;
        }
        return sortBy == ResourceSortField.NAME ? SortOrder.ASC : SortOrder.DESC;
    }

    private LocalDate today() {
        return LocalDate.now(clock.withZone(DriveTime.zone()));
    }

    private static LocalDate parse(String date) {
        if (date == null) {
            return null;
        }
        try {
            return LocalDate.parse(date);
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    private static String clip(String text, int max) {
        if (text == null || text.isBlank()) {
            return null;
        }
        String stripped = text.strip();
        return stripped.length() <= max ? stripped : stripped.substring(0, max);
    }
}
