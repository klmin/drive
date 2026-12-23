package com.thinkfree.drive.docai.assistant.search;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.thinkfree.drive.common.search.enums.FileType;
import com.thinkfree.drive.common.search.enums.SortOrder;
import com.thinkfree.drive.docai.assistant.search.FileSearchCriteria.Owner;
import com.thinkfree.drive.resource.enums.ResourceSortField;
import com.thinkfree.drive.resource.enums.ResourceType;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class CriteriaResolverTest {

    private static final int ME = 10;
    private static final int TENANT = 1;
    /** 서울 2026-12-13(일) 00:30 — UTC 로는 아직 12일. 오늘은 drive.time-zone 기준이어야 한다 */
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-12T15:30:00Z"), ZoneOffset.UTC);

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 13);

    private final AssistantUserDirectory directory = mock(AssistantUserDirectory.class);
    private final CriteriaResolver resolver = new CriteriaResolver(directory, 5, CLOCK);

    @ParameterizedTest(name = "{0} -> {1}~{2}")
    @CsvSource({
        "TODAY,       2026-12-13, 2026-12-13",
        "YESTERDAY,   2026-12-12, 2026-12-12",
        "THIS_WEEK,   2026-12-07, 2026-12-13", // 일요일이면 그 주 월요일부터
        "LAST_WEEK,   2026-11-30, 2026-12-06",
        "THIS_MONTH,  2026-12-01, 2026-12-13",
        "LAST_MONTH,  2026-11-01, 2026-11-30",
        "THIS_YEAR,   2026-01-01, 2026-12-13",
        "LAST_YEAR,   2025-01-01, 2025-12-31",
    })
    void 상대_기간은_서버가_오늘에서_계산한다(Period period, LocalDate from, LocalDate to) {
        var criteria = resolver.resolve(ME, TENANT, args(period, null, null, null));

        assertThat(criteria.from()).isEqualTo(from);
        assertThat(criteria.to()).isEqualTo(to);
        assertThat(criteria.period()).isEqualTo(period);
    }

    @Test
    void 지난달은_연_경계와_2월_말을_넘는다() {
        assertThat(CriteriaResolver.range(Period.LAST_MONTH, null, null, null, LocalDate.of(2027, 1, 5)))
                .containsExactly(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31));
        assertThat(CriteriaResolver.range(Period.LAST_MONTH, null, null, null, LocalDate.of(2028, 3, 31)))
                .containsExactly(LocalDate.of(2028, 2, 1), LocalDate.of(2028, 2, 29));
    }

    @Test
    void 최근_N일은_오늘_포함이고_범위를_벗어나면_버린다() {
        assertThat(resolver.resolve(ME, TENANT, args(Period.LAST_N_DAYS, 7, null, null)))
                .extracting(FileSearchCriteria::from, FileSearchCriteria::to)
                .containsExactly(LocalDate.of(2026, 12, 7), TODAY);
        assertThat(resolver.resolve(ME, TENANT, args(Period.LAST_N_DAYS, 0, null, null))
                        .from())
                .isNull();
        assertThat(resolver.resolve(ME, TENANT, args(Period.LAST_N_DAYS, null, null, null))
                        .period())
                .isNull();
        // period 없이 days 만 와도 최근 N일(모델이 자주 period 를 비운다)
        assertThat(resolver.resolve(ME, TENANT, args(null, 3, null, null)))
                .extracting(FileSearchCriteria::period, FileSearchCriteria::from)
                .containsExactly(Period.LAST_N_DAYS, LocalDate.of(2026, 12, 11));
    }

    @Test
    void 날짜를_받은_기간은_검증하고_미래는_오늘로_자른다() {
        assertThat(resolver.resolve(ME, TENANT, args(Period.RANGE, null, "2026-03-01", "2026-03-31")))
                .extracting(FileSearchCriteria::from, FileSearchCriteria::to)
                .containsExactly(LocalDate.of(2026, 3, 1), LocalDate.of(2026, 3, 31));
        // period 없이 날짜만 와도 RANGE, 끝이 없으면 오늘까지, 끝이 미래면 오늘까지
        assertThat(resolver.resolve(ME, TENANT, args(null, null, "2026-12-01", null)))
                .extracting(FileSearchCriteria::period, FileSearchCriteria::to)
                .containsExactly(Period.RANGE, TODAY);
        assertThat(resolver.resolve(ME, TENANT, args(Period.RANGE, null, "2026-12-01", "2027-01-31"))
                        .to())
                .isEqualTo(TODAY);
        // 틀린 값은 기간 조건만 버린다
        assertThat(resolver.resolve(ME, TENANT, args(Period.RANGE, null, "2026-13-01", null))
                        .from())
                .isNull();
        assertThat(resolver.resolve(ME, TENANT, args(Period.RANGE, null, "2026-05-01", "2026-04-01"))
                        .from())
                .isNull();
        assertThat(resolver.resolve(ME, TENANT, args(Period.RANGE, null, "2027-01-01", null))
                        .from())
                .isNull();
    }

    @Test
    void 소유자는_같은_테넌트에서_찾고_본인은_요청자다() {
        var kims = List.of(new Owner("cs.kim@acme.com", "김철수"), new Owner("cs.kim2@acme.com", "김철수"));
        when(directory.findByName(TENANT, "김철수", 5)).thenReturn(kims);
        when(directory.find(ME)).thenReturn(Optional.of(new Owner("me@acme.com", "나")));

        assertThat(resolver.resolve(ME, TENANT, owner(" 김철수 ")))
                .extracting(FileSearchCriteria::ownerQuery, FileSearchCriteria::owners)
                .containsExactly("김철수", kims);
        assertThat(resolver.resolve(ME, TENANT, owner("me")).owners()).containsExactly(new Owner("me@acme.com", "나"));
        verify(directory, never()).findByName(any(), eq("me"), anyInt()); // 본인은 이름으로 찾지 않는다
    }

    @Test
    void 말하지_않은_정렬은_최근_수정_순_방향만_빠지면_크기는_큰_것부터() {
        var none = resolver.resolve(ME, TENANT, owner(null));
        assertThat(none)
                .extracting(FileSearchCriteria::sortBy, FileSearchCriteria::sortOrder)
                .containsExactly(ResourceSortField.UPDATE, SortOrder.DESC);
        assertThat(CriteriaResolver.sortOrder(ResourceSortField.SIZE, null)).isEqualTo(SortOrder.DESC);
        assertThat(CriteriaResolver.sortOrder(ResourceSortField.NAME, null)).isEqualTo(SortOrder.ASC);
        assertThat(CriteriaResolver.sortOrder(ResourceSortField.SIZE, SortOrder.ASC))
                .isEqualTo(SortOrder.ASC);
        assertThat(none.isEmpty()).isTrue(); // 정렬만으로는 조건이 아니다
    }

    @Test
    void 칩_재검색은_소유자_ID_를_테넌트에서_다시_확인하고_모르는_ID_만이면_일치_없음으로_남긴다() {
        var kim = new Owner("cs.kim@acme.com", "김철수");
        when(directory.findByUserIds(TENANT, List.of("cs.kim@acme.com"))).thenReturn(List.of(kim));
        when(directory.findByUserIds(TENANT, List.of("x@other.com"))).thenReturn(List.of());

        var kept =
                resolver.revalidate(TENANT, criteria(null, List.of(new Owner("cs.kim@acme.com", "가짜 이름")), null, null));
        assertThat(kept.owners()).containsExactly(kim); // 이름도 서버 값으로

        var forged = resolver.revalidate(TENANT, criteria(null, List.of(new Owner("x@other.com", null)), null, null));
        assertThat(forged.ownerUnmatched()).isTrue();
        assertThat(forged.ownerQuery()).isEqualTo("x@other.com");

        var dates = resolver.revalidate(
                TENANT, criteria(null, List.of(), LocalDate.of(2026, 12, 20), LocalDate.of(2026, 12, 1)));
        assertThat(dates.from()).isNull(); // 뒤집힌 기간은 버린다
    }

    @Test
    void 이어_찾기는_직전_조건을_다시_검증하고_이번에_말한_조건만_바꾼다() {
        var kim = new Owner("cs.kim@acme.com", "김철수");
        var lee = new Owner("mh.lee@acme.com", "이민호");
        when(directory.findByUserIds(TENANT, List.of("cs.kim@acme.com"))).thenReturn(List.of(kim));
        when(directory.findByName(TENANT, "이민호", 5)).thenReturn(List.of(lee));
        var previous = new FileSearchCriteria(
                "견적서",
                FileType.PDF,
                null,
                "김철수",
                List.of(kim),
                Period.LAST_MONTH,
                LocalDate.of(2026, 11, 1),
                LocalDate.of(2026, 11, 30),
                ResourceSortField.UPDATE,
                SortOrder.DESC);

        // 형식만 바꾼다 — 나머지는 그대로
        assertThat(resolver.refine(
                        ME,
                        TENANT,
                        previous,
                        new SearchFilesArgs(
                                null, FileType.SPREADSHEET, null, null, null, null, null, null, null, null, true)))
                .isEqualTo(new FileSearchCriteria(
                        "견적서",
                        FileType.SPREADSHEET,
                        null,
                        "김철수",
                        List.of(kim),
                        Period.LAST_MONTH,
                        LocalDate.of(2026, 11, 1),
                        LocalDate.of(2026, 11, 30),
                        ResourceSortField.UPDATE,
                        SortOrder.DESC));
        // 소유자·기간·정렬을 바꾸면 그 묶음째 바뀐다
        var changed = resolver.refine(
                ME,
                TENANT,
                previous,
                new SearchFilesArgs(
                        null,
                        null,
                        null,
                        "이민호",
                        Period.THIS_WEEK,
                        null,
                        null,
                        null,
                        ResourceSortField.SIZE,
                        null,
                        true));
        assertThat(changed)
                .extracting(
                        FileSearchCriteria::keyword,
                        FileSearchCriteria::fileType,
                        FileSearchCriteria::ownerQuery,
                        FileSearchCriteria::owners,
                        FileSearchCriteria::period,
                        FileSearchCriteria::from,
                        FileSearchCriteria::sortBy,
                        FileSearchCriteria::sortOrder)
                .containsExactly(
                        "견적서",
                        FileType.PDF,
                        "이민호",
                        List.of(lee),
                        Period.THIS_WEEK,
                        LocalDate.of(2026, 12, 7),
                        ResourceSortField.SIZE,
                        SortOrder.DESC);
        // 방향만 말하면 직전 정렬 기준에 방향만
        assertThat(resolver.refine(
                        ME,
                        TENANT,
                        previous,
                        new SearchFilesArgs(null, null, null, null, null, null, null, null, null, SortOrder.ASC, true)))
                .extracting(FileSearchCriteria::sortBy, FileSearchCriteria::sortOrder)
                .containsExactly(ResourceSortField.UPDATE, SortOrder.ASC);
    }

    @Test
    void 이어_찾기의_직전_소유자가_이제_테넌트에_없으면_일치_없음으로_남는다() {
        when(directory.findByUserIds(TENANT, List.of("gone@acme.com"))).thenReturn(List.of());
        var previous = new FileSearchCriteria(
                "견적서", null, null, "김철수", List.of(new Owner("gone@acme.com", "김철수")), null, null, null, null, null);

        var refined = resolver.refine(
                ME,
                TENANT,
                previous,
                new SearchFilesArgs(null, FileType.PDF, null, null, null, null, null, null, null, null, true));

        assertThat(refined.ownerUnmatched()).isTrue();
    }

    @Test
    void 모델이_자주_하는_실수는_바로잡는다_말하지_않은_파일만_확장자_키워드() {
        var criteria = resolver.resolve(
                ME,
                TENANT,
                new SearchFilesArgs(
                        "CSV", FileType.SPREADSHEET, ResourceType.FILE, null, null, null, null, null, null, null));
        assertThat(criteria.keyword()).isNull();
        assertThat(criteria.resourceType()).isNull();
        assertThat(criteria.fileType()).isEqualTo(FileType.SPREADSHEET);
        // 폴더는 그대로, 확장자가 아닌 키워드도 그대로
        var folders = resolver.resolve(
                ME,
                TENANT,
                new SearchFilesArgs("csv 정리", null, ResourceType.FOLDER, null, null, null, null, null, null, null));
        assertThat(folders.keyword()).isEqualTo("csv 정리");
        assertThat(folders.resourceType()).isEqualTo(ResourceType.FOLDER);
    }

    @Test
    void 요약은_파일_이름_없이_조건만() {
        var criteria = new FileSearchCriteria(
                "견적서",
                FileType.PDF,
                null,
                "김철수",
                List.of(new Owner("a", "김철수"), new Owner("b", "김철수")),
                Period.LAST_MONTH,
                LocalDate.of(2026, 11, 1),
                LocalDate.of(2026, 11, 30),
                ResourceSortField.UPDATE,
                SortOrder.DESC);
        assertThat(criteria.summary()).isEqualTo("견적서 · PDF · 김철수 +1 · 2026-11-01~2026-11-30");
    }

    private static SearchFilesArgs args(Period period, Integer days, String from, String to) {
        return new SearchFilesArgs("견적서", null, null, null, period, days, from, to, null, null);
    }

    private static SearchFilesArgs owner(String owner) {
        return new SearchFilesArgs(null, null, null, owner, null, null, null, null, null, null);
    }

    private static FileSearchCriteria criteria(String ownerQuery, List<Owner> owners, LocalDate from, LocalDate to) {
        return new FileSearchCriteria("견적서", null, null, ownerQuery, owners, Period.RANGE, from, to, null, null);
    }
}
