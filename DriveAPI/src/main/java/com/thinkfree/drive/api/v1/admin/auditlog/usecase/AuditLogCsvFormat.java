package com.thinkfree.drive.api.v1.admin.auditlog.usecase;

import com.thinkfree.drive.global.time.DriveTime;
import com.thinkfree.drive.jooq.tables.records.TbAuditLogRecord;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.jooq.JSONB;

/** DB 에 저장한 감사 로그의 CSV(RFC 4180, 엑셀이 UTF-8 로 읽게 BOM) */
final class AuditLogCsvFormat {

    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private record Column(String name, Function<TbAuditLogRecord, Object> value) {}

    private static final List<Column> COLUMNS = List.of(
            new Column("eventId", TbAuditLogRecord::getAuditLogSeq),
            new Column("occurredAt", row -> format(row.getOccurredDate())),
            new Column("eventCategory", TbAuditLogRecord::getEventCategory),
            new Column("eventType", TbAuditLogRecord::getEventType),
            new Column("outcomeStatus", TbAuditLogRecord::getOutcomeStatus),
            new Column("actorName", TbAuditLogRecord::getActorName),
            new Column("actorEmail", TbAuditLogRecord::getActorEmail),
            new Column("objectType", TbAuditLogRecord::getObjectType),
            new Column("objectName", TbAuditLogRecord::getObjectName),
            new Column("objectEmail", TbAuditLogRecord::getObjectEmail),
            new Column("objectPath", TbAuditLogRecord::getObjectPath),
            new Column("channel", TbAuditLogRecord::getChannel),
            new Column("clientIp", TbAuditLogRecord::getClientIp),
            new Column("tenantName", TbAuditLogRecord::getTenantName),
            new Column("change", row -> dataOf(row.getChange())),
            new Column("targets", row -> dataOf(row.getTargets())));

    static final String HEADER = COLUMNS.stream().map(Column::name).collect(Collectors.joining(",", "\uFEFF", "\r\n"));

    private AuditLogCsvFormat() {}

    static String toLine(TbAuditLogRecord row) {
        return COLUMNS.stream()
                .map(column -> cell(column.value().apply(row)))
                .collect(Collectors.joining(",", "", "\r\n"));
    }

    /** 파일 이름 등은 사용자가 정한다 — 엑셀이 수식으로 실행하지 않게 앞에 작은따옴표를 붙인다 */
    private static String cell(Object value) {
        if (value == null) {
            return "";
        }
        String text = value.toString();
        String safe = !text.isEmpty() && "=+-@\t\r".indexOf(text.charAt(0)) >= 0 ? "'" + text : text;
        return '"' + safe.replace("\"", "\"\"") + '"';
    }

    private static String format(Instant occurred) {
        return DATE_TIME.withZone(DriveTime.zone()).format(occurred);
    }

    private static String dataOf(JSONB json) {
        return json == null ? null : json.data();
    }
}
