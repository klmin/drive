package com.stowbase.identity.adapter.in.web.user.apikey.converter;

import com.stowbase.common.page.request.CursorPagingRequest;
import com.stowbase.common.time.StowbaseTime;
import com.stowbase.identity.adapter.in.web.user.apikey.request.UserApiKeyCreateRequest;
import com.stowbase.identity.adapter.in.web.user.apikey.request.UserApiKeyExpireDateUpdateRequest;
import com.stowbase.identity.application.apikey.command.ApiKeyExpireDateUpdateCommand;
import com.stowbase.identity.application.apikey.command.ApiKeyIssueCommand;
import com.stowbase.identity.application.apikey.command.ApiKeyListCommand;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring", imports = StowbaseTime.class)
public interface UserApiKeyRequestConverter {

    /** 조회 범위는 ApiKeyScope 로 따로 넘긴다 */
    @Mapping(target = "tenantSeq", ignore = true)
    @Mapping(target = "registerUserSeq", ignore = true)
    @Mapping(target = "cursorValue", source = "cv")
    @Mapping(target = "cursorId", source = "ci")
    @Mapping(target = "cursorType", source = "ct")
    @Mapping(target = "pageSize", source = "ps")
    ApiKeyListCommand toListCommand(CursorPagingRequest pagingRequest);

    /** 로그인 사용자 정보는 ApiKeyActor 로 따로 넘긴다 */
    @Mapping(target = "tenantSeq", ignore = true)
    @Mapping(target = "targetUserSeq", ignore = true)
    @Mapping(target = "expireDate", expression = "java(StowbaseTime.endOfDay(request.expireDate()))")
    @Mapping(target = "roleType", ignore = true) // 키 역할은 경로로 정해진다(슈퍼관리자 경로만 지정)
    ApiKeyIssueCommand toIssueCommand(UserApiKeyCreateRequest request);

    /** 경로 변수(apiKeySeq)와 요청 본문(expireDate)을 하나의 Command 로 합친다 */
    @Mapping(target = "expireDate", expression = "java(StowbaseTime.endOfDay(request.expireDate()))")
    ApiKeyExpireDateUpdateCommand toExpireDateUpdateCommand(
            Integer apiKeySeq, UserApiKeyExpireDateUpdateRequest request);
}
