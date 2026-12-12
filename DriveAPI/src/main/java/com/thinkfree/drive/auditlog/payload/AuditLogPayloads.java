package com.thinkfree.drive.auditlog.payload;

import com.thinkfree.drive.auditlog.context.AuditLogContext;
import com.thinkfree.drive.auditlog.enums.AccessMethod;
import com.thinkfree.drive.auditlog.enums.EventName;
import com.thinkfree.drive.auditlog.support.AccessMethodResolver;
import com.thinkfree.drive.global.security.CustomUserDetails;
import com.thinkfree.drive.global.security.TenantContext;
import com.thinkfree.drive.util.IpUtil;
import com.thinkfree.drive.util.SecurityUtil;
import jakarta.servlet.http.HttpServletRequest;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.time.Instant;

/**
 * 공통 필드(테넌트·행위자·접근 경로·IP)를 지금 스레드의 요청/인증 컨텍스트에서 판정해 {@link AuditLogContext}와 합친다.
 * {@link com.thinkfree.drive.auditlog.aspect.AuditLogAspect}와 {@link com.thinkfree.drive.auditlog.recorder.ImmediateAuditLogRecorder}가 같은 규칙을 쓴다.
 * 요청 컨텍스트가 살아 있는 동안 불러야 한다.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class AuditLogPayloads {

    public static AuditLogPayload of(EventName eventName, AuditLogContext context, boolean success) {
        Integer tenantSeq = (context != null && context.getTenantSeq() != null) ? context.getTenantSeq() : TenantContext.get();
        Actor actor = resolveActor(context);
        AccessMethod accessMethod = AccessMethodResolver.resolve(context != null ? context.getAccessMethod() : null);

        return AuditLogPayload.builder()
                .eventRegisterDate(Instant.now())
                .tenantSeq(tenantSeq)
                .userSeq(actor.userSeq())
                .userId(actor.userId())
                .userName(actor.userName())
                .eventCategory(eventName.getEventCategory())
                .eventName(eventName)
                .objectSeq(context != null ? context.getObjectSeq() : null)
                .objectUserId(context != null ? context.getObjectUserId() : null)
                .objectName(context != null ? context.getObjectName() : null)
                .resourcePath(stripTrailingSlash(context != null ? context.getResourcePath() : null))
                .targetTenantSeq(context != null ? context.getTargetTenantSeq() : null)
                .targetTenantName(context != null ? context.getTargetTenantName() : null)
                .targetUserSeq(context != null ? context.getTargetUserSeq() : null)
                .targetUserId(context != null ? context.getTargetUserId() : null)
                .targetUserName(context != null ? context.getTargetUserName() : null)
                .beforeValue(context != null ? context.getBeforeValue() : null)
                .afterValue(context != null ? context.getAfterValue() : null)
                .accessMethod(accessMethod)
                .ipAddress(resolveIpAddress())
                // context에 outcome override가 있으면 그대로 사용(상태 변화 이벤트 등), 없으면 메서드 종료 결과로 판정.
                .outcomeStatus(context != null && context.getOutcomeStatus() != null
                        ? context.getOutcomeStatus()
                        : (success ? "SUCCESS" : "FAILURE"))
                .build();
    }

    // resourcePath 표기용 trailing slash 제거. null/빈값·슬래시 없는 값은 그대로 둔다.
    private static String stripTrailingSlash(String path) {
        if (path == null || !path.endsWith("/")) {
            return path;
        }
        return path.substring(0, path.length() - 1);
    }

    private static Actor resolveActor(AuditLogContext context) {
        if (context != null && context.getActorUserSeq() != null) {
            return new Actor(context.getActorUserSeq(), context.getActorUserId(), context.getActorUserName());
        }

        CustomUserDetails userDetails = SecurityUtil.getUserDetails();
        if (userDetails == null) {
            return new Actor(null, null, null);
        }
        return new Actor(userDetails.getUserSeq(), userDetails.getUserId(), userDetails.getUsername());
    }

    private static String resolveIpAddress() {
        HttpServletRequest request = currentRequestOrNull();
        return request != null ? IpUtil.extractClientIp(request) : null;
    }

    private static HttpServletRequest currentRequestOrNull() {
        var attrs = RequestContextHolder.getRequestAttributes();
        return (attrs instanceof ServletRequestAttributes s) ? s.getRequest() : null;
    }

    private record Actor(Integer userSeq, String userId, String userName) {
    }
}
