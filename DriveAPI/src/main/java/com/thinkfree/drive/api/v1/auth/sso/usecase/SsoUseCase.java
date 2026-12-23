package com.thinkfree.drive.api.v1.auth.sso.usecase;

import com.thinkfree.drive.api.v1.auth.enums.LoginType;
import com.thinkfree.drive.api.v1.auth.sso.converter.SsoRequestConverter;
import com.thinkfree.drive.api.v1.auth.sso.converter.SsoResponseConverter;
import com.thinkfree.drive.api.v1.auth.sso.request.SsoOidcCallbackRequest;
import com.thinkfree.drive.api.v1.auth.sso.request.SsoSignupRequest;
import com.thinkfree.drive.api.v1.auth.sso.response.SsoCallbackResponse;
import com.thinkfree.drive.api.v1.auth.sso.response.SsoJwtLoginResponse;
import com.thinkfree.drive.api.v1.auth.sso.response.SsoLoginStartResponse;
import com.thinkfree.drive.api.v1.auth.sso.response.SsoSessionResponse;
import com.thinkfree.drive.api.v1.auth.sso.response.SsoSignupResponse;
import com.thinkfree.drive.application.quota.TenantUserQuotaGuard;
import com.thinkfree.drive.auditlog.aspect.annotation.AuditLog;
import com.thinkfree.drive.auth.model.SsoSignupClaims;
import com.thinkfree.drive.auth.service.LoginConfigService;
import com.thinkfree.drive.auth.utils.JwtProvider;
import com.thinkfree.drive.constants.DriveConstants;
import com.thinkfree.drive.global.exception.ApiRuntimeException;
import com.thinkfree.drive.global.security.TenantContext;
import com.thinkfree.drive.signup.registry.SignupRegistry;
import com.thinkfree.drive.signup.service.SignupService;
import com.thinkfree.drive.sso.exception.SsoErrorCode;
import com.thinkfree.drive.sso.protocol.oidc.dto.OidcSignupDto;
import com.thinkfree.drive.sso.provider.data.SsoProviderDetailData;
import com.thinkfree.drive.sso.provider.enums.SsoProviderProtocolType;
import com.thinkfree.drive.sso.provider.service.SsoProviderFindService;
import com.thinkfree.drive.sso.registry.SsoServiceRegistry;
import com.thinkfree.drive.sso.result.SsoAuthorizationStart;
import com.thinkfree.drive.sso.service.SsoJwtLoginService;
import com.thinkfree.drive.sso.service.SsoOidcLoginGuard;
import com.thinkfree.drive.sso.service.SsoService;
import com.thinkfree.drive.sso.session.SsoSessionTokenUseGuard;
import com.thinkfree.drive.user.enums.SignupType;
import com.thinkfree.drive.util.LogSafe;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

@Service
@RequiredArgsConstructor
@Slf4j
public class SsoUseCase {

    private final SsoRequestConverter ssoRequestConverter;
    private final SsoResponseConverter ssoResponseConverter;
    private final SsoProviderFindService ssoProviderFindService;
    private final SsoServiceRegistry ssoServiceRegistry;
    private final SignupRegistry signupRegistry;
    private final JwtProvider jwtProvider;
    private final SsoJwtLoginService ssoJwtLoginService;
    private final SsoOidcLoginGuard ssoOidcLoginGuard;
    private final LoginConfigService loginConfigService;
    private final TenantUserQuotaGuard tenantUserQuotaGuard;
    private final SsoSessionTokenUseGuard ssoSessionTokenUseGuard;

    /** 실패해도 예외를 내지 않고 오류 세션 토큰과 프론트 주소를 돌려준다 — 브라우저가 이 주소로 직접 들어오므로 JSON 화면에 멈추지 않게 */
    public SsoLoginStartResponse startLogin(int ssoProviderSeq) {
        try {
            int tenantSeq = TenantContext.getOrThrow();

            SsoProviderDetailData detail = ssoProviderFindService.findDetailById(ssoProviderSeq);
            var provider = detail.getSsoProviderData();
            // 로그인 방식·범위·소유·활성 — 콜백에서도 같은 검사를 한다
            ssoOidcLoginGuard.verify(tenantSeq, provider);

            SsoProviderProtocolType protocolType = provider.getProtocolType();
            SsoService ssoService = ssoServiceRegistry.get(protocolType);
            SsoAuthorizationStart start = ssoService.buildAuthorizationUrl(detail);
            log.info("[SSO] login redirect. ssoProviderSeq : {}", ssoProviderSeq);
            return SsoLoginStartResponse.toIdp(start.authorizationUrl(), start.browserSecret());
        } catch (ApiRuntimeException e) {
            var errorCode = e.getCode();
            log.error("[SSO] login 시작 오류. ssoProviderSeq : {}, code : {}", ssoProviderSeq, errorCode.getErrorCode());
            return startFailed(errorCode.getErrorCode(), errorCode.getStatus().value());
        } catch (RuntimeException e) {
            log.error("[SSO] login 시작 중 예상하지 못한 오류. ssoProviderSeq : {}", ssoProviderSeq, e);
            return startFailed(
                    SsoErrorCode.INTERNAL_ERROR.getErrorCode(),
                    SsoErrorCode.INTERNAL_ERROR.getStatus().value());
        }
    }

    private SsoLoginStartResponse startFailed(String errorCode, int status) {
        var error = errorResponse(ssoServiceRegistry.get(SsoProviderProtocolType.OIDC), errorCode, status);
        return SsoLoginStartResponse.failed(error.redirectUrl(), error.token());
    }

    @AuditLog
    public SsoCallbackResponse handleOidcCallback(SsoOidcCallbackRequest request, String browserSecret) {
        log.info("[SSO] OIDC callback 수신"); // code·state 는 인가 코드·서명 값이라 남기지 않는다
        var ssoService = ssoServiceRegistry.get(SsoProviderProtocolType.OIDC);
        // 어떤 실패든 오류 토큰을 담아 프론트로 돌려보낸다 — 여기서 예외가 나가면 사용자는 콜백 주소의 JSON 화면에 멈춘다
        try {
            if (StringUtils.hasText(request.error())) {
                // 사용자 취소(access_denied)·IdP 설정 오류 등. error_description 은 IdP 가 정한 자유 문장이라 남기지 않는다
                log.warn("[SSO] IdP 가 오류로 응답. error : {}", LogSafe.of(request.error()));
                throw ApiRuntimeException.type(SsoErrorCode.OIDC_IDP_ERROR);
            }
            if (!StringUtils.hasText(request.code()) || !StringUtils.hasText(request.state())) {
                throw ApiRuntimeException.type(SsoErrorCode.INVALID_STATE);
            }
            var result = ssoService.handleCallback(request.code(), request.state(), browserSecret);
            return new SsoCallbackResponse(result.token(), ssoService.redirectUrl());
        } catch (ApiRuntimeException e) {
            var errorCode = e.getCode();
            log.error("[SSO] callback 오류. code : {}", errorCode.getErrorCode());
            return errorResponse(
                    ssoService, errorCode.getErrorCode(), errorCode.getStatus().value());
        } catch (RuntimeException e) {
            log.error("[SSO] callback 처리 중 예상하지 못한 오류.", e);
            return errorResponse(
                    ssoService,
                    SsoErrorCode.INTERNAL_ERROR.getErrorCode(),
                    SsoErrorCode.INTERNAL_ERROR.getStatus().value());
        }
    }

    private SsoCallbackResponse errorResponse(SsoService ssoService, String errorCode, int status) {
        var token = jwtProvider.createSsoErrorToken(errorCode, status, SsoProviderProtocolType.OIDC);
        return new SsoCallbackResponse(token, ssoService.redirectUrl());
    }

    @AuditLog
    public SsoSessionResponse resolveSession(String ssoSessionToken, HttpServletRequest httpRequest) {

        if (!StringUtils.hasText(ssoSessionToken)) {
            log.info("## Required Sso Session Token ##");
            throw ApiRuntimeException.type(SsoErrorCode.REQUIRED_SSO_SESSION_TOKEN);
        }

        try {
            Claims claims = jwtProvider.getClaims(ssoSessionToken);
            consumeOnce(claims);
            String protocol = claims.get(JwtProvider.CLAIMS_PROTOCOL, String.class);
            SsoProviderProtocolType protocolType = SsoProviderProtocolType.from(protocol);
            SsoService ssoService = ssoServiceRegistry.get(protocolType);
            var result = ssoService.resolveSessionToken(claims, httpRequest);
            log.info(
                    "[SSO] session 교환 결과 : {}",
                    result.getClass().getSimpleName()); // 결과에 Drive access·refresh 토큰이 있어 타입만
            return ssoResponseConverter.toSsoSessionResponse(result);
        } catch (JwtException e) {
            log.error("[SSO] 유효하지 않은 ssoSessionToken", e);
            throw ApiRuntimeException.type(SsoErrorCode.INVALID_SSO_SESSION_TOKEN);
        }
    }

    /**
     * 세션 토큰은 한 번만 바꿔 준다 — 상태 없는 JWT 라 막지 않으면 만료 전까지 같은 토큰으로 로그인 토큰을 몇 번이든 받는다.
     * 표시는 토큰이 만료될 때까지만 있으면 된다(그 뒤엔 서명 검증에서 걸린다).
     */
    private void consumeOnce(Claims claims) {
        String tokenId = claims.getId();
        if (!StringUtils.hasText(tokenId)) {
            log.warn("[SSO] jti 없는 세션 토큰");
            throw ApiRuntimeException.type(SsoErrorCode.INVALID_SSO_SESSION_TOKEN);
        }
        if (!ssoSessionTokenUseGuard.markUsed(TenantContext.getOrThrow(), tokenId, JwtProvider.SSO_SESSION_TOKEN_TTL)) {
            log.warn("[SSO] 이미 사용한 세션 토큰");
            throw ApiRuntimeException.type(SsoErrorCode.INVALID_SSO_SESSION_TOKEN);
        }
    }

    @Deprecated
    @Transactional // 테넌트 총 용량 판정의 테넌트 행 잠금을 가입(사용자 INSERT) 커밋까지 유지
    public SsoSignupResponse signup(SsoSignupRequest request, HttpServletRequest httpServletRequest) {

        SsoSignupClaims ssoSignupClaims;

        try {
            ssoSignupClaims = jwtProvider.parseSsoSignupToken(request.st());
        } catch (JwtException e) {
            throw ApiRuntimeException.type(SsoErrorCode.INVALID_SIGNUP_TOKEN);
        }

        SignupType signupType = getSignupType(ssoSignupClaims.protocolType());
        SignupService signupService = signupRegistry.get(signupType);
        OidcSignupDto dto = ssoRequestConverter.toOidcSignupDto(ssoSignupClaims, request);
        // 가입 계정은 기본 할당량(1GB)으로 만들어진다 — 테넌트 총 용량 안에 들어가는지 먼저 본다
        tenantUserQuotaGuard.ensureAssignable(dto.tenantSeq(), DriveConstants.DEFAULT_USER_QUOTA_BYTE);
        var result = signupService.signup(dto, httpServletRequest);
        return ssoResponseConverter.toSsoSignupResponse(result);
    }

    @Deprecated
    private SignupType getSignupType(SsoProviderProtocolType protocolType) {
        return switch (protocolType) {
            case OIDC -> SignupType.SSO_OIDC;
            case SAML -> SignupType.SSO_SAML;
            default -> throw ApiRuntimeException.type(SsoErrorCode.UNSUPPORTED_PROTOCOL);
        };
    }

    @AuditLog
    public SsoJwtLoginResponse jwtLogin(String externalToken, String driveAccessToken, HttpServletRequest httpRequest) {
        int tenantSeq = TenantContext.getOrThrow();
        loginConfigService.validateLoginType(tenantSeq, LoginType.JWT);
        var result = ssoJwtLoginService.login(externalToken, driveAccessToken, tenantSeq, httpRequest);
        return ssoResponseConverter.toSsoJwtLoginResponse(result);
    }
}
