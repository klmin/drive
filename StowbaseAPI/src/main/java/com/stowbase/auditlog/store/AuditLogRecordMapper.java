package com.thinkfree.drive.auditlog.store;

import com.thinkfree.drive.auditlog.payload.AuditLogPayload;
import com.thinkfree.drive.auditlog.sender.impl.AuditLogPayloadToEventInMapper;
import com.thinkfree.drive.jooq.tables.records.TbAuditLogRecord;
import com.thinkfree.governance.sdk.json.jackson.JacksonJsonCodec;
import com.thinkfree.governance.sdk.model.Scope;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Optional;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.jooq.JSONB;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** 감사 이벤트 → tb_audit_log 행. Governance 로 보낼 때와 같은 변환을 거쳐, 어디에 저장하든 조회 결과가 같다 */
@Component
@RequiredArgsConstructor
class AuditLogRecordMapper {

    /** 변환을 통과시키기만 한다 — 저장하는 값은 비어 있다(tenant_seq·tenant_name 모두 NULL) */
    private static final Scope NO_TENANT =
            Scope.newBuilder().setType("PLATFORM").setId("0").build();

    /** JSON 문자열 안의 NUL. 앞의 역슬래시가 짝수 개일 때만 이스케이프다(홀수면 글자 그대로의 "\\u0000") */
    private static final Pattern ESCAPED_NUL = Pattern.compile("(?<!\\\\)((?:\\\\\\\\)*)\\\\u0000");

    private final AuditLogPayloadToEventInMapper eventMapper;
    private final JsonMapper jsonMapper;
    private final JacksonJsonCodec sdkCodec = new JacksonJsonCodec();

    TbAuditLogRecord toRecord(AuditLogPayload payload) {
        JsonNode event = toEvent(payload);
        var row = new TbAuditLogRecord();
        row.setTenantSeq(payload.getTenantSeq());
        row.setAccountSeq(accountOf(payload));
        row.setTenantName(text(event, "/scope/name"));
        row.setOccurredDate(payload.getEventRegisterDate());
        row.setEventType(text(event, "/eventType"));
        row.setEventCategory(text(event, "/sourceEventCategory"));
        row.setActorType(text(event, "/actor/type"));
        row.setActorId(text(event, "/actor/id"));
        row.setActorName(text(event, "/actor/name"));
        row.setActorEmail(text(event, "/actor/email"));
        row.setObjectType(text(event, "/object/type"));
        row.setObjectId(text(event, "/object/id"));
        row.setObjectName(text(event, "/object/name"));
        row.setObjectEmail(text(event, "/object/email"));
        row.setObjectPath(text(event, "/object/path"));
        row.setOutcomeStatus(text(event, "/outcome/status"));
        row.setChannel(text(event, "/context/channel"));
        row.setClientIp(text(event, "/context/clientIp"));
        row.setChange(json(event, "/change"));
        row.setTargets(json(event, "/targets"));
        return row;
    }

    /** 접속 기록이면 그 계정 — 로그인·로그아웃은 행위자, 비밀번호 변경은 대상. 아니면 null */
    static Integer accountOf(AuditLogPayload payload) {
        if (!"SUCCESS".equals(payload.getOutcomeStatus())) {
            return null;
        }
        return switch (payload.getEventName()) {
            case LOGIN_SUCCESS, LOGOUT -> payload.getUserSeq();
            case USER_PASSWORD_CHANGE, ADMIN_PASSWORD_CHANGE ->
                payload.getObjectSeq() == null ? null : Math.toIntExact(payload.getObjectSeq());
            default -> null;
        };
    }

    private JsonNode toEvent(AuditLogPayload payload) {
        try {
            return jsonMapper.readTree(sdkCodec.write(eventMapper.toEventIn(payload, NO_TENANT)));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** PG 의 text·jsonb 는 NUL 을 담지 못한다 — 파일 이름 등에 섞여 들어와도 기록은 남긴다 */
    private static String text(JsonNode event, String path) {
        return Optional.ofNullable(event.at(path).asStringOpt().orElse(null))
                .map(value -> value.replace("\u0000", ""))
                .orElse(null);
    }

    private JSONB json(JsonNode event, String path) {
        JsonNode node = event.at(path);
        return node.isMissingNode() || node.isNull() || node.isEmpty()
                ? null
                : JSONB.valueOf(
                        ESCAPED_NUL.matcher(jsonMapper.writeValueAsString(node)).replaceAll("$1"));
    }
}
