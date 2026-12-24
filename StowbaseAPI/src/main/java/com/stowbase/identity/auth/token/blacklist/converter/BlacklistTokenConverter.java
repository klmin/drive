package com.stowbase.identity.auth.token.blacklist.converter;

import com.stowbase.identity.auth.model.LoginTokenClaims;
import com.stowbase.identity.auth.token.blacklist.entity.BlacklistToken;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring")
public interface BlacklistTokenConverter {

    @Mapping(target = "tokenHash", source = "tokenHash")
    @Mapping(target = "userSeq", source = "claims.userSeq")
    @Mapping(target = "issuedDate", source = "claims.iat")
    @Mapping(target = "expirationDate", source = "claims.exp")
    BlacklistToken toSaveBlacklistToken(LoginTokenClaims claims, String tokenHash);
}
