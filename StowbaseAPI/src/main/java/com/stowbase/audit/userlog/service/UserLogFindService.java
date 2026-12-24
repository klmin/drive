package com.stowbase.audit.userlog.service;

import com.stowbase.audit.store.AuditLogRepository;
import com.stowbase.audit.userlog.data.UserLogData;
import com.stowbase.audit.userlog.enums.ActivityType;
import com.stowbase.audit.userlog.enums.ActorType;
import com.stowbase.common.geoip.IpLocationService;
import com.stowbase.common.page.CursorApiPage;
import com.stowbase.common.page.request.CursorPagingRequest;
import com.stowbase.common.page.response.CursorPaginationResponse;
import com.stowbase.jooq.tables.records.TbAuditLogRecord;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** 계정별 접속 기록(로그인·로그아웃·비밀번호 변경) — 감사 로그에서 그 계정이 주인인 것만 읽는다 */
@Service
@RequiredArgsConstructor
public class UserLogFindService {

    private static final int MAX_PAGE_SIZE = 200;

    private final AuditLogRepository auditLogRepository;
    private final IpLocationService ipLocationService;

    /** 최신순. 이 계정을 볼 수 있는지는 호출자가 확인한다(본인의 userSeq, 관리자는 {@code @TenantUser}) */
    public CursorPaginationResponse<UserLogData> findMyLogs(Integer userSeq, CursorPagingRequest pagingRequest) {
        int size = Math.min(pagingRequest.ps(), MAX_PAGE_SIZE);
        List<UserLogData> logs = auditLogRepository.findByAccount(userSeq, pagingRequest.ci(), size).stream()
                .map(this::toData)
                .toList();
        return CursorPaginationResponse.of(logs, CursorApiPage.of(logs, size, null, UserLogData::getUserLogSeq, null));
    }

    private UserLogData toData(TbAuditLogRecord row) {
        ActivityType activityType = switch (row.getEventType()) {
            case "LOGIN" -> ActivityType.LOGIN;
            case "LOGOUT" -> ActivityType.LOGOUT;
            default -> ActivityType.CHANGE_PASSWORD;
        };
        boolean self = String.valueOf(row.getAccountSeq()).equals(row.getActorId());
        return new UserLogData(
                row.getAuditLogSeq(),
                row.getAccountSeq(),
                ipLocationService.getCountryFromIp(row.getClientIp()),
                row.getClientIp(),
                activityType,
                self ? ActorType.USER : ActorType.ADMIN,
                row.getOccurredDate());
    }
}
