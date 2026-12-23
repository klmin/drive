package com.stowbase.audit.adapter.in.web.admin.auditlog.usecase;

import com.stowbase.audit.adapter.in.web.admin.auditlog.request.AuditLogSearchRequest;
import com.stowbase.common.exception.ApiException;
import com.stowbase.common.time.StowbaseTime;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;

/** 내보내기 기간(from 이상, to 미만). 비우면 최근 92일 */
record AuditLogExportRange(Instant from, Instant to) {

    /** 선택 날짜 기준 상한(시작일·종료일 포함). 달력 3개월은 89~92일이라 어떤 3개월 구간도 담긴다. */
    private static final int MAX_DAYS = 92;

    private static final DateTimeFormatter FILE_NAME_DATE = DateTimeFormatter.ofPattern("yyyyMMdd");

    static AuditLogExportRange of(AuditLogSearchRequest request) {
        Instant to = request.to() != null ? StowbaseTime.endExclusive(request.to()) : Instant.now();
        Instant from =
                request.from() != null ? StowbaseTime.startOfDay(request.from()) : to.minus(Duration.ofDays(MAX_DAYS));
        if (!from.isBefore(to)) {
            throw new ApiException("조회 종료일이 시작일보다 빠릅니다.");
        }
        // 시각 간격이 아니라 날짜 수로 판정한다 — DST 종료일이 끼면 같은 92일이 92일+1시간이 된다.
        if (request.from() != null) {
            LocalDate toDate = request.to() != null ? request.to() : StowbaseTime.toLocalDate(to);
            if (ChronoUnit.DAYS.between(request.from(), toDate) >= MAX_DAYS) {
                throw new ApiException("감사 로그 내보내기 기간은 최대 " + MAX_DAYS + "일입니다.");
            }
        }
        return new AuditLogExportRange(from, to);
    }

    String fileName() {
        DateTimeFormatter format = FILE_NAME_DATE.withZone(StowbaseTime.zone());
        return "audit-events_%s-%s.csv".formatted(format.format(from), format.format(to));
    }
}
