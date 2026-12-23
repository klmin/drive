package com.thinkfree.drive.api.v1.admin.auditlog.usecase;

import com.thinkfree.drive.api.page.ApiPage;
import com.thinkfree.drive.api.page.request.PagingRequest;
import com.thinkfree.drive.api.page.response.PaginationResponse;
import com.thinkfree.drive.api.v1.admin.auditlog.enums.AuditEventType;
import com.thinkfree.drive.api.v1.admin.auditlog.request.AuditLogSearchRequest;
import com.thinkfree.drive.api.v1.admin.auditlog.response.AuditLogCsvExport;
import com.thinkfree.drive.api.v1.admin.auditlog.response.AuditLogItemResponse;
import com.thinkfree.drive.auditlog.store.AuditLogRepository;
import com.thinkfree.drive.auditlog.store.AuditLogRepository.Filter;
import com.thinkfree.drive.global.security.TenantContext;
import com.thinkfree.drive.global.time.DriveTime;
import com.thinkfree.drive.jooq.tables.records.TbAuditLogRecord;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.jooq.JSONB;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/** tb_audit_log 에 저장한 감사 로그의 조회 — Governance 로 보내지 않는 설치(기본) */
@Service
@ConditionalOnProperty(name = "governance.audit.enabled", havingValue = "false", matchIfMissing = true)
@RequiredArgsConstructor
public class DbAuditLogQueryUseCase implements AuditLogQueryUseCase {

    /** Governance 조회와 같은 상한 */
    private static final int MAX_PAGE_SIZE = 200;

    private static final int EXPORT_BATCH_SIZE = 1_000;
    private static final int MAX_CONCURRENT_EXPORTS = 10;
    private static final int MAX_CONCURRENT_EXPORTS_PER_TENANT = 3;
    private static final TypeReference<Map<String, Object>> CHANGE = new TypeReference<>() {};
    private static final TypeReference<List<Object>> TARGETS = new TypeReference<>() {};

    private final AuditLogRepository repository;
    private final JsonMapper jsonMapper;
    private final AuditLogExportSlots exportSlots =
            new AuditLogExportSlots(MAX_CONCURRENT_EXPORTS, MAX_CONCURRENT_EXPORTS_PER_TENANT);

    @Override
    public PaginationResponse<AuditLogItemResponse> search(AuditLogSearchRequest request, PagingRequest paging) {
        int tenantSeq = TenantContext.getOrThrow();
        Filter filter = toFilter(
                request,
                request.from() == null ? null : DriveTime.startOfDay(request.from()),
                request.to() == null ? null : DriveTime.endExclusive(request.to()));
        int size = Math.min(paging.ps(), MAX_PAGE_SIZE);
        long offset = (paging.pi() - 1L) * size;
        List<AuditLogItemResponse> items = repository.findPage(tenantSeq, filter, offset, size).stream()
                .map(this::toResponse)
                .toList();
        return PaginationResponse.of(items, ApiPage.of(repository.count(tenantSeq, filter), paging.pi(), size));
    }

    @Override
    public AuditLogCsvExport export(AuditLogSearchRequest request) {
        AuditLogExportRange range = AuditLogExportRange.of(request);
        int tenantSeq = TenantContext.getOrThrow();
        Filter filter = toFilter(request, range.from(), range.to());
        exportSlots.acquire(tenantSeq);
        return new AuditLogCsvExport(range.fileName(), output -> {
            try {
                writeCsv(tenantSeq, filter, output);
            } finally {
                exportSlots.release(tenantSeq);
            }
        });
    }

    /** 묶음마다 따로 읽는다 — 느린 다운로드가 DB 연결을 붙잡지 않고, 전체를 메모리에 들지도 않는다 */
    private void writeCsv(int tenantSeq, Filter filter, OutputStream output) throws IOException {
        var writer = new BufferedWriter(new OutputStreamWriter(output, StandardCharsets.UTF_8));
        writer.write(AuditLogCsvFormat.HEADER);
        TbAuditLogRecord last = null;
        List<TbAuditLogRecord> batch;
        do {
            batch = repository.findAfter(tenantSeq, filter, last, EXPORT_BATCH_SIZE);
            for (TbAuditLogRecord row : batch) {
                writer.write(AuditLogCsvFormat.toLine(row));
                last = row;
            }
            writer.flush();
        } while (batch.size() == EXPORT_BATCH_SIZE);
    }

    private static Filter toFilter(AuditLogSearchRequest request, Instant from, Instant to) {
        List<String> eventTypes = Optional.ofNullable(request.eventTypes()).orElse(List.of()).stream()
                .filter(Objects::nonNull)
                .map(AuditEventType::name)
                .toList();
        return Filter.of(
                StringUtils.hasText(request.actorEmail()) ? request.actorEmail().trim() : null,
                from,
                to,
                nameOf(request.eventCategory()),
                eventTypes,
                nameOf(request.channel()),
                StringUtils.hasText(request.outcomeStatus()) ? request.outcomeStatus() : null);
    }

    private static String nameOf(Enum<?> value) {
        return value == null ? null : value.name();
    }

    private AuditLogItemResponse toResponse(TbAuditLogRecord row) {
        return new AuditLogItemResponse(
                String.valueOf(row.getAuditLogSeq()),
                row.getOccurredDate(),
                row.getEventType(),
                row.getEventCategory(),
                row.getActorType(),
                row.getActorName(),
                row.getActorEmail(),
                row.getObjectType(),
                row.getObjectName(),
                row.getObjectEmail(),
                row.getObjectPath(),
                row.getOutcomeStatus(),
                null,
                row.getChannel(),
                row.getClientIp(),
                String.valueOf(row.getTenantSeq()),
                row.getTenantName(),
                read(row.getChange(), CHANGE),
                read(row.getTargets(), TARGETS));
    }

    private <T> T read(JSONB json, TypeReference<T> type) {
        return json == null ? null : jsonMapper.readValue(json.data(), type);
    }
}
