package com.stowbase.api.v1.superadmin.tenant.converter;

import com.stowbase.api.v1.superadmin.tenant.request.SuperAdminTenantCreateRequest;
import com.stowbase.api.v1.superadmin.tenant.request.SuperAdminTenantUpdateRequest;
import com.stowbase.common.page.query.CursorPaginationQuery;
import com.stowbase.common.page.request.CursorPagingRequest;
import com.stowbase.tenant.dto.TenantSaveDto;
import com.stowbase.tenant.dto.TenantUpdateDto;
import com.stowbase.tenant.enums.TenantType;
import com.stowbase.tenant.enums.TenantUserMode;
import com.stowbase.tenant.query.TenantListQuery;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(
        componentModel = "spring",
        imports = {CursorPaginationQuery.class})
public interface SuperAdminTenantRequestConverter {

    @Mapping(
            target = "page",
            expression =
                    "java(CursorPaginationQuery.of(pagingRequest.cv(), pagingRequest.ci(), pagingRequest.ct(), pagingRequest.ps()))")
    TenantListQuery toTenantListQuery(CursorPagingRequest pagingRequest, TenantType tenantType);

    @Mapping(target = "tenantName", source = "request.tn")
    TenantSaveDto toSaveDto(
            SuperAdminTenantCreateRequest request,
            String subdomain,
            Integer baseDomainSeq,
            String domain,
            TenantType tenantType,
            TenantUserMode userMode);

    @Mapping(target = "tenantName", source = "request.tn")
    TenantUpdateDto toUpdateDto(
            Integer tenantSeq,
            SuperAdminTenantUpdateRequest request,
            String subdomain,
            Integer baseDomainSeq,
            String domain);
}
