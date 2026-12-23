package com.stowbase.tenant.converter;

import com.stowbase.api.v1.auth.enums.LoginType;
import com.stowbase.tenant.dto.TenantSaveDto;
import com.stowbase.tenant.entity.Tenant;
import com.stowbase.tenant.enums.TenantStatus;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(
        componentModel = "spring",
        imports = {TenantStatus.class, LoginType.class})
public interface TenantConverter {

    @Mapping(target = "status", expression = "java(TenantStatus.ACTIVE)")
    @Mapping(target = "loginType", expression = "java(LoginType.LOCAL)")
    Tenant toSaveTenant(TenantSaveDto dto);
}
