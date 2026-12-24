package com.stowbase.identity.adapter.in.web.auth.response;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.stowbase.identity.auth.result.LoginResult;
import com.stowbase.identity.user.enums.DefaultLandingPage;
import com.stowbase.identity.user.enums.RoleType;
import com.stowbase.identity.user.enums.UserLanguage;
import java.util.List;
import lombok.Builder;
import lombok.Getter;

@Builder
@Getter
public class LoginResponse implements AuthLoginResponse {
    private Integer userSeq;
    private String userId;
    private String userName;
    private Long totalQuotaByte;
    private Long useQuotaByte;
    private List<RoleType> roles;
    private UserLanguage userLanguage;
    private DefaultLandingPage defaultLandingPage;
    /** Set-Cookie 로만 내려준다 */
    @JsonIgnore
    private String accessToken;

    @JsonIgnore
    private String refreshToken;

    private Boolean hasChangedPassword;
    private String baseDomain;
    private Boolean isFirstLogin;

    /** 로그인 결과 → 웹 응답(필드 1:1 — isFirstLogin 은 관리자 로그인에서만 값, 그 외 null) */
    public static LoginResponse from(LoginResult result) {
        return LoginResponse.builder()
                .userSeq(result.getUserSeq())
                .userId(result.getUserId())
                .userName(result.getUserName())
                .totalQuotaByte(result.getTotalQuotaByte())
                .useQuotaByte(result.getUseQuotaByte())
                .roles(result.getRoles())
                .userLanguage(result.getUserLanguage())
                .defaultLandingPage(result.getDefaultLandingPage())
                .accessToken(result.getAccessToken())
                .refreshToken(result.getRefreshToken())
                .hasChangedPassword(result.getHasChangedPassword())
                .baseDomain(result.getBaseDomain())
                .isFirstLogin(result.getIsFirstLogin())
                .build();
    }
}
