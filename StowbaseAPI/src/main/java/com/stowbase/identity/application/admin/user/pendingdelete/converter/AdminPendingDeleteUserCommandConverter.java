package com.stowbase.identity.application.admin.user.pendingdelete.converter;

import com.stowbase.common.page.query.CursorPaginationQuery;
import com.stowbase.common.time.StowbaseTime;
import com.stowbase.identity.application.admin.user.pendingdelete.command.AdminPendingDeleteUserListCommand;
import com.stowbase.identity.user.query.UserPendingDeleteListQuery;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

/**
 * application Command → 도메인 query 변환 전담. 웹 요청 → Command 변환은 api.v1 AdminPendingDeleteUserRequestConverter가 담당한다.
 * 날짜 경계(시작일 자정 이상 ~ 종료일 다음 날 자정 미만) 변환을 여기서 수행한다 (구 api.v1 컨버터와 동일 정책).
 */
@Mapper(
        componentModel = "spring",
        imports = {CursorPaginationQuery.class, StowbaseTime.class})
public interface AdminPendingDeleteUserCommandConverter {

    @Mapping(
            target = "page",
            expression =
                    "java(CursorPaginationQuery.of(command.cursorValue(), command.cursorId(), command.cursorType(), command.pageSize()))")
    @Mapping(
            target = "pendingDeleteStartDate",
            expression = "java(StowbaseTime.startOfDay(command.pendingDeleteStartDate()))")
    @Mapping(
            target = "pendingDeleteEndDate",
            expression = "java(StowbaseTime.endExclusive(command.pendingDeleteEndDate()))")
    @Mapping(
            target = "deleteScheduleStartDate",
            expression = "java(StowbaseTime.startOfDay(command.deleteScheduleStartDate()))")
    @Mapping(
            target = "deleteScheduleEndDate",
            expression = "java(StowbaseTime.endExclusive(command.deleteScheduleEndDate()))")
    @Mapping(target = "tenantSeq", source = "tenantSeq")
    UserPendingDeleteListQuery toListQuery(AdminPendingDeleteUserListCommand command, Integer tenantSeq);
}
