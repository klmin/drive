package com.stowbase.identity.tenant.converter;

import com.stowbase.identity.tenant.dto.TenantSaveDto;
import com.stowbase.identity.tenant.entity.Tenant;
import com.stowbase.identity.tenant.enums.LoginType;
import com.stowbase.identity.tenant.enums.TenantStatus;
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
