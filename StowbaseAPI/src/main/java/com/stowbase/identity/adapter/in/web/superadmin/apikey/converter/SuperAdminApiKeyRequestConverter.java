package com.stowbase.identity.adapter.in.web.superadmin.apikey.converter;

import com.stowbase.common.page.request.CursorPagingRequest;
import com.stowbase.common.time.StowbaseTime;
import com.stowbase.identity.adapter.in.web.superadmin.apikey.request.SuperAdminApiKeyCreateRequest;
import com.stowbase.identity.adapter.in.web.superadmin.apikey.request.SuperAdminApiKeyExpireDateUpdateRequest;
import com.stowbase.identity.application.apikey.command.ApiKeyExpireDateUpdateCommand;
import com.stowbase.identity.application.apikey.command.ApiKeyIssueCommand;
import com.stowbase.identity.application.apikey.command.ApiKeyListCommand;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring", imports = StowbaseTime.class)
public interface SuperAdminApiKeyRequestConverter {

    /** 조회 범위는 ApiKeyScope 로 따로 넘긴다 */
    @Mapping(target = "tenantSeq", source = "tenantSeq")
    @Mapping(target = "registerUserSeq", source = "registerUserSeq")
    @Mapping(target = "cursorValue", source = "pagingRequest.cv")
    @Mapping(target = "cursorId", source = "pagingRequest.ci")
    @Mapping(target = "cursorType", source = "pagingRequest.ct")
    @Mapping(target = "pageSize", source = "pagingRequest.ps")
    ApiKeyListCommand toListCommand(CursorPagingRequest pagingRequest, Integer tenantSeq, Integer registerUserSeq);

    /** 로그인 사용자 정보는 ApiKeyActor 로 따로 넘긴다 */
    @Mapping(target = "targetUserSeq", source = "userSeq")
    @Mapping(target = "expireDate", expression = "java(StowbaseTime.endOfDay(request.expireDate()))")
    @Mapping(target = "isProtected", expression = "java(Boolean.TRUE.equals(request.pt()))")
    ApiKeyIssueCommand toIssueCommand(SuperAdminApiKeyCreateRequest request);

    /** 경로 변수(apiKeySeq)와 요청 본문(expireDate)을 하나의 Command 로 합친다 */
    @Mapping(target = "expireDate", expression = "java(StowbaseTime.endOfDay(request.expireDate()))")
    ApiKeyExpireDateUpdateCommand toExpireDateUpdateCommand(
            Integer apiKeySeq, SuperAdminApiKeyExpireDateUpdateRequest request);
}
