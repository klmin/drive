package com.stowbase.identity.adapter.in.web.superadmin.loginsetting.converter;

import com.stowbase.common.exception.ApiRuntimeException;
import com.stowbase.identity.adapter.in.web.loginsetting.request.JwtConfigRequest;
import com.stowbase.identity.adapter.in.web.loginsetting.request.OidcConfigRequest;
import com.stowbase.identity.adapter.in.web.loginsetting.request.ProviderItemRequest;
import com.stowbase.identity.adapter.in.web.loginsetting.response.JwtConfigResponse;
import com.stowbase.identity.adapter.in.web.loginsetting.response.OidcConfigResponse;
import com.stowbase.identity.adapter.in.web.loginsetting.response.SsoProtocolConfigResponse;
import com.stowbase.identity.adapter.in.web.superadmin.loginsetting.request.SuperAdminLoginSettingSaveRequest;
import com.stowbase.identity.sso.protocol.dto.SsoProtocolUpsertDto;
import com.stowbase.identity.sso.protocol.exception.SsoProtocolErrorCode;
import com.stowbase.identity.sso.protocol.jwt.data.SsoJwtConfigData;
import com.stowbase.identity.sso.protocol.jwt.dto.SsoJwtConfigDto;
import com.stowbase.identity.sso.protocol.oidc.data.SsoOidcConfigData;
import com.stowbase.identity.sso.protocol.oidc.dto.SsoOidcConfigDto;
import com.stowbase.identity.sso.provider.data.SsoProviderData;
import com.stowbase.identity.sso.provider.data.SsoProviderDetailData;
import com.stowbase.identity.sso.provider.dto.SsoProviderUpsertDto;
import com.stowbase.identity.sso.provider.enums.SsoProviderProtocolType;
import com.stowbase.identity.sso.provider.enums.SsoProviderScope;
import com.stowbase.identity.superadmin.loginsetting.dto.SuperAdminLoginSettingUpsertDto;
import com.stowbase.identity.tenant.enums.LoginType;
import java.util.List;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.Named;
import org.springframework.util.StringUtils;

@Mapper(
        componentModel = "spring",
        imports = {
            ApiRuntimeException.class,
            SsoProtocolErrorCode.class,
            SsoProviderProtocolType.class,
            SsoProviderScope.class
        })
public interface SuperAdminLoginSettingRequestConverter {

    default SsoProviderProtocolType toProtocolType(LoginType loginType) {
        return switch (loginType) {
            case OIDC -> SsoProviderProtocolType.OIDC;
            case JWT -> SsoProviderProtocolType.JWT;
            default -> throw ApiRuntimeException.type(SsoProtocolErrorCode.UNSUPPORTED_PROTOCOL);
        };
    }

    @Mapping(target = "loginType", source = "l")
    @Mapping(target = "isEnforced", constant = "true")
    SuperAdminLoginSettingUpsertDto toEnforcedUpsertDto(SuperAdminLoginSettingSaveRequest request);

    default SsoProtocolConfigResponse toConfigResponse(SsoProviderDetailData detail) {
        var providerData = detail.getSsoProviderData();
        return switch (providerData.getProtocolType()) {
            case OIDC -> toOidcConfigResponse(providerData, (SsoOidcConfigData) detail.getSsoProtocolData());
            case JWT -> toJwtConfigResponse(providerData, (SsoJwtConfigData) detail.getSsoProtocolData());
            case SAML -> throw ApiRuntimeException.type(SsoProtocolErrorCode.PROTOCOL_CONFIG_MISMATCH);
        };
    }

    @Mapping(target = "ssoProviderSeq", source = "providerData.ssoProviderSeq")
    OidcConfigResponse toOidcConfigResponse(SsoProviderData providerData, SsoOidcConfigData oidcData);

    @Mapping(target = "ssoProviderSeq", source = "providerData.ssoProviderSeq")
    JwtConfigResponse toJwtConfigResponse(SsoProviderData providerData, SsoJwtConfigData jwtData);

    default List<SsoProviderUpsertDto> toSsoProviderUpsertDtoList(
            List<ProviderItemRequest> items, SsoProviderProtocolType protocolType) {
        return items.stream().map(item -> toUpsertDto(item, protocolType)).toList();
    }

    default SsoProviderUpsertDto toUpsertDto(ProviderItemRequest item, SsoProviderProtocolType protocolType) {
        var protocolUpsertDto = switch (protocolType) {
            case OIDC -> toOidcUpsertDto((OidcConfigRequest) item.config());
            case JWT -> toJwtUpsertDto((JwtConfigRequest) item.config());
            case SAML -> throw ApiRuntimeException.type(SsoProtocolErrorCode.UNSUPPORTED_PROTOCOL);
        };
        return toSsoProviderUpsertDto(item, protocolType, protocolUpsertDto);
    }

    @Mapping(target = "allowIdpInitiated", constant = "false")
    SsoOidcConfigDto.Upsert toOidcUpsertDto(OidcConfigRequest req);

    @Mapping(target = "publicKey", source = "publicKey", qualifiedByName = "stripPemHeaders")
    SsoJwtConfigDto.Upsert toJwtUpsertDto(JwtConfigRequest req);

    @Mapping(target = "tenantSeq", ignore = true)
    @Mapping(target = "scope", expression = "java(SsoProviderScope.GLOBAL)")
    @Mapping(
            target = "status",
            expression =
                    "java(protocolType == SsoProviderProtocolType.JWT ? com.stowbase.identity.sso.provider.enums.SsoProviderStatus.ACTIVE : item.status())")
    SsoProviderUpsertDto toSsoProviderUpsertDto(
            ProviderItemRequest item, SsoProviderProtocolType protocolType, SsoProtocolUpsertDto protocolUpsertDto);

    @Named("stripPemHeaders")
    default String stripPemHeaders(String pem) {
        if (!StringUtils.hasText(pem)) {
            return null;
        }
        return pem.replace("-----BEGIN PUBLIC KEY-----", "")
                .replace("-----END PUBLIC KEY-----", "")
                .replaceAll("\\s", "");
    }
}
