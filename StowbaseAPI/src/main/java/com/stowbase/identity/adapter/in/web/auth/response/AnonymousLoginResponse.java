package com.stowbase.identity.adapter.in.web.auth.response;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.stowbase.identity.auth.result.AnonymousLoginResult;
import com.stowbase.identity.user.enums.RoleType;
import com.stowbase.identity.user.enums.UserLanguage;
import java.util.List;
import lombok.Builder;
import lombok.Getter;

@Builder
@Getter
public class AnonymousLoginResponse {
    private Integer userSeq;
    private String userId;
    private String userName;
    private List<RoleType> roles;
    private UserLanguage userLanguage;
    /** Set-Cookie 로만 내려준다 */
    @JsonIgnore
    private String accessToken;

    @JsonIgnore
    private String refreshToken;

    private String baseDomain;

    public static AnonymousLoginResponse from(AnonymousLoginResult result) {
        return AnonymousLoginResponse.builder()
                .userSeq(result.userSeq())
                .userId(result.userId())
                .userName(result.userName())
                .roles(result.roles())
                .userLanguage(result.userLanguage())
                .accessToken(result.accessToken())
                .refreshToken(result.refreshToken())
                .baseDomain(result.baseDomain())
                .build();
    }
}
