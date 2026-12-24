package com.stowbase.identity.sso.identity.converter;

import com.stowbase.identity.sso.identity.dto.UserSsoIdentitySaveDto;
import com.stowbase.identity.sso.identity.entity.UserSsoIdentity;
import com.stowbase.identity.sso.identity.query.UserSsoIdentityFindQuery;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface UserSsoIdentityConverter {
    UserSsoIdentityFindQuery toSsoIdentityFindQuery(Integer ssoProviderSeq, Integer tenantSeq, String subject);

    UserSsoIdentity toSaveUserSsoIdentity(UserSsoIdentitySaveDto dto);

    UserSsoIdentitySaveDto toIdentitySaveDto(
            Integer userSeq, Integer tenantSeq, Integer ssoProviderSeq, String subject, String email, String name);
}
