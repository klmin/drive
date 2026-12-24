package com.stowbase.identity.sso.service;

import com.stowbase.common.exception.ApiRuntimeException;
import com.stowbase.common.security.TenantContext;
import com.stowbase.common.util.LogSafe;
import com.stowbase.common.util.StringUtil;
import com.stowbase.identity.auth.audit.LoginAuditService;
import com.stowbase.identity.auth.enums.JwtType;
import com.stowbase.identity.auth.model.SsoStateClaims;
import com.stowbase.identity.auth.result.LoginTokenResult;
import com.stowbase.identity.auth.service.AuthService;
import com.stowbase.identity.auth.service.LoginTokenIssuer;
import com.stowbase.identity.auth.utils.JwtProvider;
import com.stowbase.identity.mfa.result.MfaChallengeResult;
import com.stowbase.identity.mfa.result.MfaSetupChallengeResult;
import com.stowbase.identity.mfa.service.MfaService;
import com.stowbase.identity.security.TenantGuard;
import com.stowbase.identity.sso.converter.SsoConverter;
import com.stowbase.identity.sso.exception.SsoErrorCode;
import com.stowbase.identity.sso.handler.SsoAuthHandler;
import com.stowbase.identity.sso.handler.oidc.OidcBrowserBinding;
import com.stowbase.identity.sso.handler.params.OidcCallbackParams;
import com.stowbase.identity.sso.handler.params.SsoCallbackParams;
import com.stowbase.identity.sso.identity.data.UserSsoIdentityData;
import com.stowbase.identity.sso.identity.dto.UserSsoIdentitySaveDto;
import com.stowbase.identity.sso.identity.service.UserSsoIdentityFindService;
import com.stowbase.identity.sso.identity.service.UserSsoIdentityService;
import com.stowbase.identity.sso.model.SsoUserInfo;
import com.stowbase.identity.sso.properties.SsoProperties;
import com.stowbase.identity.sso.protocol.data.SsoProtocolData;
import com.stowbase.identity.sso.provider.data.SsoProviderData;
import com.stowbase.identity.sso.provider.data.SsoProviderDetailData;
import com.stowbase.identity.sso.provider.enums.SsoProviderProtocolType;
import com.stowbase.identity.sso.provider.enums.SsoProviderScope;
import com.stowbase.identity.sso.provider.enums.SsoProviderStatus;
import com.stowbase.identity.sso.provider.service.SsoProviderFindService;
import com.stowbase.identity.sso.registry.SsoHandlerRegistry;
import com.stowbase.identity.sso.result.SsoAuthorizationStart;
import com.stowbase.identity.sso.result.SsoCallbackResult;
import com.stowbase.identity.sso.result.SsoSessionTokenResult;
import com.stowbase.identity.tenant.domain.ClientDomainService;
import com.stowbase.identity.user.audit.UserAuditLookupService;
import com.stowbase.identity.user.data.UserAuthData;
import com.stowbase.identity.user.data.UserDetailData;
import com.stowbase.identity.user.enums.MfaStatus;
import com.stowbase.identity.user.enums.RoleType;
import com.stowbase.identity.user.enums.UserStatus;
import com.stowbase.identity.user.service.UserFindService;
import com.stowbase.platform.systemconfig.service.SystemConfigFindService;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.micrometer.common.util.StringUtils;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

@Slf4j
@Service
@RequiredArgsConstructor
public class SsoOidcService implements SsoService {

    private final SsoConverter ssoConverter;
    private final SsoProviderFindService ssoProviderFindService;
    private final UserSsoIdentityFindService userSsoIdentityFindService;
    private final UserSsoIdentityService userSsoIdentityService;
    private final SsoHandlerRegistry handlerRegistry;
    private final JwtProvider jwtProvider;
    private final ClientDomainService clientDomainService;
    private final SystemConfigFindService systemConfigFindService;
    private final UserFindService userFindService;
    private final MfaService mfaService;
    private final SsoProperties ssoProperties;
    private final AuthService authService;
    private final LoginTokenIssuer loginTokenIssuer;
    private final UserAuditLookupService userAuditLookupService;
    private final LoginAuditService loginAuditService;
    private final SsoOidcLoginGuard ssoOidcLoginGuard;

    @Override
    public SsoProviderProtocolType supports() {
        return SsoProviderProtocolType.OIDC;
    }

    @Override
    public SsoAuthorizationStart buildAuthorizationUrl(SsoProviderDetailData detail) {

        SsoProviderData ssoProviderData = detail.getSsoProviderData();
        SsoProtocolData ssoProtocolData = detail.getSsoProtocolData();

        if (SsoProviderStatus.ACTIVE != ssoProviderData.getStatus()) {
            throw ApiRuntimeException.type(SsoErrorCode.PROVIDER_DISABLED);
        }

        int ssoProviderSeq = ssoProviderData.getSsoProviderSeq();
        SsoAuthHandler handler = handlerRegistry.get(ssoProviderData.getProtocolType());
        String callbackUrl = buildCallBackUrl(handler.callbackPath());
        int tenantSeqForState = ssoProviderData.getScope() == SsoProviderScope.GLOBAL
                ? TenantContext.getOrThrow()
                : ssoProviderData.getTenantSeq();
        // state 는 "우리가 만든 값"만 증명한다. 같은 브라우저가 시작했는지는 쿠키 비밀값으로 본다(로그인 CSRF 차단)
        OidcBrowserBinding binding = OidcBrowserBinding.create();
        String state = jwtProvider.createSsoStateToken(ssoProviderSeq, tenantSeqForState, binding.bindingHash());

        log.info(
                "[SSO] buildAuthorizationUrl. providerSeq : {}, callbackUrl : {}",
                ssoProviderSeq,
                LogSafe.of(callbackUrl));
        String authorizationUrl = handler.buildAuthorizationUrl(ssoProtocolData, state, callbackUrl, binding);
        return new SsoAuthorizationStart(authorizationUrl, binding.secret());
    }

    // 트랜잭션을 걸지 않는다 — IdP 토큰 교환·JWKS 조회 동안 DB 커넥션을 쥐면 IdP 가 느릴 때 풀이 마른다.
    // 쓰기(identity 저장·lastCallbackAt 갱신)는 각각 한 문장이라 리포지토리 트랜잭션으로 충분하다
    @Override
    public SsoCallbackResult handleCallback(String code, String state, String browserSecret) {

        SsoStateClaims stateClaims = validateState(state);
        Integer ssoProviderSeq = stateClaims.ssoProviderSeq();
        Integer tenantSeq = stateClaims.tenantSeq();

        TenantGuard.verifyOwnership(tenantSeq, SsoErrorCode.INVALID_STATE);

        if (!OidcBrowserBinding.matches(browserSecret, stateClaims.browserBindingHash())) {
            // 쿠키가 없거나(다른 브라우저·만료) state 와 짝이 아니다 — 남이 시작한 로그인 응답을 이 브라우저에 넣은 경우
            log.warn(
                    "[SSO] state 와 브라우저 바인딩 불일치. providerSeq : {}, cookie : {}",
                    ssoProviderSeq,
                    browserSecret == null ? "없음" : "존재");
            throw ApiRuntimeException.type(SsoErrorCode.INVALID_STATE);
        }
        OidcBrowserBinding binding = new OidcBrowserBinding(browserSecret);

        SsoProviderDetailData detail = ssoProviderFindService.findDetailById(ssoProviderSeq);
        SsoProviderData provider = detail.getSsoProviderData();
        SsoProtocolData config = detail.getSsoProtocolData();
        // 로그인을 시작한 뒤 관리자가 provider 를 끄거나 로그인 방식을 바꿨을 수 있다 — IdP 를 부르기 전에 시작 때와 같은 기준으로 다시 본다
        ssoOidcLoginGuard.verify(tenantSeq, provider);
        SsoAuthHandler handler = handlerRegistry.get(provider.getProtocolType());
        String callbackUrl = buildCallBackUrl(handler.callbackPath());

        SsoCallbackParams params = new OidcCallbackParams(code, callbackUrl, binding);
        SsoUserInfo userInfo = handler.handleCallback(provider, config, params);

        // email·이름은 개인정보라 남기지 않는다
        log.info("[SSO] callback 수신. providerSeq : {}, tenantSeq : {}", ssoProviderSeq, provider.getTenantSeq());

        UserSsoIdentityData userSsoIdentityData =
                userSsoIdentityFindService.findWithUser(ssoProviderSeq, tenantSeq, userInfo.subject());

        if (userSsoIdentityData != null) {
            var token = buildTokenForExistingUser(userSsoIdentityData, tenantSeq);
            return new SsoCallbackResult(token);
        }

        var userId = userInfo.email();

        if (StringUtils.isBlank(userId)) {
            throw ApiRuntimeException.type(SsoErrorCode.OIDC_USER_NOT_FOUND);
        }

        // 처음 연결은 email 로 기존 계정을 찾는다 — IdP 가 확인하지 않았다고 밝힌 email 로는 남의 계정에 붙이지 않는다.
        // 클레임이 아예 없는 IdP(예: 일부 기업용 IdP)는 테넌트 관리자가 등록한 IdP 를 믿고 허용한다
        if (Boolean.FALSE.equals(userInfo.emailVerified())) {
            log.warn(
                    "[SSO] email_verified=false 라 email 로 계정 연결하지 않음. providerSeq : {}, tenantSeq : {}",
                    ssoProviderSeq,
                    tenantSeq);
            throw ApiRuntimeException.type(SsoErrorCode.OIDC_USER_NOT_FOUND);
        }

        var user = userFindService.findActiveAuthInTenant(userId, tenantSeq);

        var token = buildTokenForExistingUser(user, userInfo, ssoProviderSeq, tenantSeq);
        return new SsoCallbackResult(token);
    }

    private String buildTokenForExistingUser(UserSsoIdentityData data, int tenantSeq) {
        var ssoIdentitySeq = data.getSsoIdentitySeq();
        var userSeq = data.getUserSeq();

        if (data.getUserStatus() == UserStatus.INACTIVE) {
            log.error("[SSO] 비활성화 계정. ssoIdentitySeq : {}, userSeq : {}", ssoIdentitySeq, userSeq);
            recordLoginFailed(userSeq);
            throw ApiRuntimeException.type(SsoErrorCode.ACCOUNT_INACTIVE);
        }
        if (data.getUserStatus() == UserStatus.PENDING_DELETE) {
            log.error("[SSO] 삭제 대기 계정. ssoIdentitySeq : {}, userSeq : {}", ssoIdentitySeq, userSeq);
            recordLoginFailed(userSeq);
            throw ApiRuntimeException.type(SsoErrorCode.ACCOUNT_PENDING_DELETE);
        }
        if (tenantSeq != data.getTenantSeq()) {
            log.error(
                    "[SSO] 테넌트 불일치. ssoIdentitySeq : {}, userSeq : {}, tenantSeq : {}, identityTenantSeq : {}",
                    ssoIdentitySeq,
                    userSeq,
                    tenantSeq,
                    data.getTenantSeq());
            recordLoginFailed(userSeq);
            throw ApiRuntimeException.type(SsoErrorCode.OIDC_USER_NOT_FOUND);
        }

        userSsoIdentityService.updateLastCallbackAt(ssoIdentitySeq, Instant.now());
        boolean tenantMfaEnabled =
                systemConfigFindService.findMfaStatusConfig(tenantSeq).isEnabled();
        if (tenantMfaEnabled) {
            if (MfaStatus.ENABLED == data.getMfaStatus()) {
                log.info("[SSO] MFA 필요. ssoIdentitySeq : {}, userSeq : {}", ssoIdentitySeq, userSeq);
                return jwtProvider.createSsoMfaToken(userSeq, tenantSeq, SsoProviderProtocolType.OIDC);
            }
            log.info("[SSO] MFA 설정 필요. ssoIdentitySeq : {}, userSeq : {}", ssoIdentitySeq, userSeq);
            return jwtProvider.createSsoMfaSetupToken(userSeq, tenantSeq, SsoProviderProtocolType.OIDC);
        }

        log.info("[SSO] 기존 SSO 유저 로그인 확인. ssoIdentitySeq : {}, userSeq : {}", ssoIdentitySeq, userSeq);
        return jwtProvider.createSsoLoginToken(userSeq, tenantSeq, SsoProviderProtocolType.OIDC);
    }

    private String buildTokenForExistingUser(
            UserAuthData user, SsoUserInfo userInfo, int ssoProviderSeq, int tenantSeq) {
        var userSeq = user.getUserSeq();

        // subject 로 못 찾았는데 이 Provider 연결이 이미 있다 = IdP 쪽 계정이 바뀌었다(지웠다 다시 만듦, email 재배정 등).
        // 새 subject 로 자동으로 갈아타면 email 을 넘겨받은 다른 사람이 이 계정을 가져갈 수 있으므로 거절한다
        if (userSsoIdentityFindService.isLinkedToProvider(userSeq, ssoProviderSeq)) {
            log.warn("[SSO] 이미 다른 subject 로 연결된 계정. userSeq : {}, ssoProviderSeq : {}", userSeq, ssoProviderSeq);
            recordLoginFailed(userSeq);
            throw ApiRuntimeException.type(SsoErrorCode.IDENTITY_SUBJECT_CHANGED);
        }

        var saveDto = UserSsoIdentitySaveDto.builder()
                .userSeq(userSeq)
                .tenantSeq(tenantSeq)
                .ssoProviderSeq(ssoProviderSeq)
                .subject(userInfo.subject())
                .email(userInfo.email())
                .name(userInfo.name())
                .build();
        userSsoIdentityService.save(saveDto);
        log.info("[SSO] 최초 SSO 연결 완료. userSeq : {}, ssoProviderSeq : {}", userSeq, ssoProviderSeq);

        boolean tenantMfaEnabled =
                systemConfigFindService.findMfaStatusConfig(tenantSeq).isEnabled();
        if (tenantMfaEnabled) {
            if (MfaStatus.ENABLED == user.getMfaStatus()) {
                log.info("[SSO] MFA 필요. userSeq : {}", userSeq);
                return jwtProvider.createSsoMfaToken(userSeq, tenantSeq, SsoProviderProtocolType.OIDC);
            }
            log.info("[SSO] MFA 설정 필요. userSeq : {}", userSeq);
            return jwtProvider.createSsoMfaSetupToken(userSeq, tenantSeq, SsoProviderProtocolType.OIDC);
        }

        log.info("[SSO] 기존 일반 유저 SSO 연결 후 로그인. userSeq : {}", userSeq);
        return jwtProvider.createSsoLoginToken(userSeq, tenantSeq, SsoProviderProtocolType.OIDC);
    }

    @Override
    public SsoSessionTokenResult resolveSessionToken(Claims claims) {

        String type;

        try {
            type = claims.get(JwtProvider.CLAIMS_TYPE, String.class);
        } catch (JwtException e) {
            throw ApiRuntimeException.type(SsoErrorCode.INVALID_SSO_SESSION_TOKEN);
        }

        JwtType jwtType = JwtType.findByName(type);

        return switch (jwtType) {
            case SSO_LOGIN -> {
                var ssoSessionContext = resolveVerifiedContext(claims);
                UserAuthData user;
                try {
                    user = userFindService.findActiveAuthInTenant(
                            ssoSessionContext.userSeq, ssoSessionContext.tenantSeq);
                } catch (RuntimeException e) {
                    recordLoginFailed(ssoSessionContext.userSeq);
                    throw e;
                }
                LoginTokenResult loginTokenResult = loginTokenIssuer.issue(user, RoleType.USER);
                yield ssoConverter.toSessionTokenLoginResult(
                        user,
                        authService.heldRoles(user.getUserSeq()),
                        loginTokenResult.accessToken(),
                        loginTokenResult.refreshToken());
            }
            case SSO_MFA_VERIFY -> {
                var ssoSessionContext = resolveVerifiedContext(claims);
                UserAuthData user =
                        userFindService.findActiveAuthInTenant(ssoSessionContext.userSeq, ssoSessionContext.tenantSeq);
                MfaChallengeResult result = mfaService.issueMfaChallenge(user.getUserSeq(), user.getMfaMethod());
                yield ssoConverter.toSessionTokenMfaResult(
                        result.challengeToken(), result.expiresIn(), result.challengeType());
            }
            case SSO_MFA_SETUP -> {
                var ssoSessionContext = resolveVerifiedContext(claims);
                MfaSetupChallengeResult result = mfaService.issueMfaSetupChallenge(ssoSessionContext.userSeq);
                yield ssoConverter.toSessionTokenMfaSetupResult(result.setupToken(), result.expiresIn());
            }
            case SSO_ERROR -> {
                String errorCode = claims.get(JwtProvider.CLAIMS_ERROR_CODE, String.class);
                int errorStatus = claims.get(JwtProvider.CLAIMS_ERROR_STATUS, Integer.class);
                yield ssoConverter.toSessionTokenErrorResult(errorCode, errorStatus);
            }
            default -> throw ApiRuntimeException.type(SsoErrorCode.INVALID_SSO_SESSION_TOKEN);
        };
    }

    private record SsoSessionContext(int userSeq, int tenantSeq) {}

    private SsoSessionContext resolveVerifiedContext(Claims claims) {
        Integer userSeq = claims.get(JwtProvider.CLAIMS_USER_SEQ, Integer.class);
        Integer tenantSeq = claims.get(JwtProvider.CLAIMS_TENANT_SEQ, Integer.class);
        try {
            TenantGuard.verifyOwnership(tenantSeq, SsoErrorCode.INVALID_SSO_SESSION_TOKEN);
        } catch (RuntimeException e) {
            recordLoginFailed(userSeq);
            throw e;
        }
        return new SsoSessionContext(userSeq, tenantSeq);
    }

    // 토큰(claims)에서 이미 뽑은 userSeq로 실제 존재하는 계정인지 조회해서 actor를 채운다.
    // findByUserSeq 자체가 실패하면(계정 완전삭제 등) actor를 못 채우니 이 경우엔 기록하지 않는다.
    private void recordLoginFailed(Integer userSeq) {
        try {
            UserDetailData user = userAuditLookupService.findUser(userSeq);
            loginAuditService.recordLoginFailure(user);
        } catch (RuntimeException e) {
            log.warn("[SSO] LOGIN_FAILED 기록용 유저 조회 실패. userSeq : {}", userSeq, e);
        }
    }

    private SsoStateClaims validateState(String state) {
        try {
            return jwtProvider.validateSsoState(state);
        } catch (Exception e) {
            log.warn("[SSO] state 검증 실패: {}", e.getMessage());
            throw ApiRuntimeException.type(SsoErrorCode.INVALID_STATE);
        }
    }

    private String buildCallBackUrl(String callbackPath) {
        return clientDomainService.getDomainBackEnd(TenantContext.getOrThrow()) + callbackPath;
    }

    @Override
    public String redirectUrl() {
        return StringUtil.buildUrl(
                clientDomainService.getDomain(TenantContext.getOrThrow()), ssoProperties.frontendCallbackPath());
    }
}
