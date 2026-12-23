package com.stowbase.common.time;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class StowbaseTimeTest {

    @AfterEach
    void restore() {
        StowbaseTime.configure(ZoneId.of(StowbaseTime.DEFAULT_ZONE_ID));
    }

    @Test
    void 기본_시간대는_서울이고_하루_범위는_반열린_구간이다() {
        LocalDate day = LocalDate.of(2026, 10, 7);

        assertThat(StowbaseTime.zone()).isEqualTo(ZoneId.of("Asia/Seoul"));
        assertThat(StowbaseTime.startOfDay(day)).isEqualTo(Instant.parse("2026-10-06T15:00:00Z"));
        assertThat(StowbaseTime.endExclusive(day)).isEqualTo(Instant.parse("2026-10-07T15:00:00Z"));
    }

    @Test
    void 설정_시간대를_따른다() {
        StowbaseTime.configure(ZoneId.of("UTC"));
        LocalDate day = LocalDate.of(2026, 10, 7);

        assertThat(StowbaseTime.startOfDay(day)).isEqualTo(Instant.parse("2026-10-07T00:00:00Z"));
        assertThat(StowbaseTime.endExclusive(day)).isEqualTo(Instant.parse("2026-10-08T00:00:00Z"));
        assertThat(StowbaseTime.toInstant(LocalDateTime.of(2026, 10, 7, 9, 0)))
                .isEqualTo(Instant.parse("2026-10-07T09:00:00Z"));
    }

    @Test
    void 벽시계와_Instant_왕복() {
        Instant instant = Instant.parse("2026-10-07T14:59:59.500Z");

        assertThat(StowbaseTime.toLocal(instant)).isEqualTo(LocalDateTime.of(2026, 10, 7, 23, 59, 59, 500_000_000));
        assertThat(StowbaseTime.toLocalDate(instant)).isEqualTo(LocalDate.of(2026, 10, 7));
        assertThat(StowbaseTime.toInstant(StowbaseTime.toLocal(instant))).isEqualTo(instant);
    }

    @Test
    void null_은_null() {
        assertThat(StowbaseTime.toInstant(null)).isNull();
        assertThat(StowbaseTime.toLocal(null)).isNull();
        assertThat(StowbaseTime.startOfDay(null)).isNull();
        assertThat(StowbaseTime.endExclusive(null)).isNull();
        assertThat(StowbaseTime.toLocalDate(null)).isNull();
    }
}
