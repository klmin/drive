package com.stowbase.sso.protocol.oidc.dto;

import com.stowbase.sso.protocol.dto.SsoProtocolUpsertDto;
import lombok.Builder;
import lombok.Getter;

@Getter
@Builder
public class SsoOidcConfigDto {
    
    @Getter
    @Builder
    public static class Upsert implements SsoProtocolUpsertDto {
        private String issuerUrl;
        private String clientId;
        private String clientSecret;
        private String scopes;
        private String allowIdpInitiated;
    }


}
