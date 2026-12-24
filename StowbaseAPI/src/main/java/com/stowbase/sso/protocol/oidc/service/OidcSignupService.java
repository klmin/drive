package com.stowbase.sso.protocol.oidc.service;

import com.stowbase.auth.result.LoginTokenResult;
import com.stowbase.auth.service.LoginTokenIssuer;
import com.stowbase.common.constants.StowbaseConstants;
import com.stowbase.common.exception.ApiRuntimeException;
import com.stowbase.platform.license.service.LicenseService;
import com.stowbase.quota.service.QuotaService;
import com.stowbase.signup.dto.SignupDto;
import com.stowbase.signup.result.SignupResult;
import com.stowbase.signup.service.SignupService;
import com.stowbase.sso.identity.dto.UserSsoIdentitySaveDto;
import com.stowbase.sso.identity.service.UserSsoIdentityService;
import com.stowbase.sso.protocol.oidc.converter.OidcSignupConverter;
import com.stowbase.sso.protocol.oidc.dto.OidcSignupDto;
import com.stowbase.tenant.policy.TenantFeature;
import com.stowbase.tenant.policy.TenantPolicy;
import com.stowbase.user.data.UserDetailData;
import com.stowbase.user.entity.User;
import com.stowbase.user.enums.DefaultLandingPage;
import com.stowbase.user.enums.RoleType;
import com.stowbase.user.enums.SignupType;
import com.stowbase.user.enums.UserLanguage;
import com.stowbase.user.enums.UserStatus;
import com.stowbase.user.exception.UserErrorCode;
import com.stowbase.user.repository.UserRepository;
import com.stowbase.user.role.dto.UserRoleAssignmentDto;
import com.stowbase.user.role.service.UserRoleService;
import com.stowbase.user.service.UserFindService;
import com.stowbase.user.service.UserService;
import com.stowbase.user.validation.EmailValidator;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

@Slf4j
@Service
@RequiredArgsConstructor
@Transactional
public class OidcSignupService implements SignupService {

    private final UserRepository userRepository;
    private final UserService userService;
    private final UserFindService userFindService;
    private final LoginTokenIssuer loginTokenIssuer;
    private final QuotaService quotaService;
    private final OidcSignupConverter oidcSignupConverter;
    private final UserSsoIdentityService userSsoIdentityService;
    private final LicenseService licenseService;
    private final UserRoleService userRoleService;
    private final TenantPolicy tenantPolicy;

    @Override
    public SignupType supports() {
        return SignupType.SSO_OIDC;
    }

    /**
     * 지금 사용안함.
     * @param dto
     * @return
     */
    @Override
    public SignupResult signup(SignupDto dto) {
        OidcSignupDto signupDto = (OidcSignupDto) dto;
        tenantPolicy.require(signupDto.tenantSeq(), TenantFeature.USER_REGISTER);

        String email = signupDto.email();
        String userId = StringUtils.hasText(email) ? email : signupDto.requestEmail();
        String userName = signupDto.requestName();

        EmailValidator.validateOrThrow(userId);
        userService.exists(signupDto.tenantSeq(), userId);

        long totalQuotaByte = StowbaseConstants.DEFAULT_USER_QUOTA_BYTE; // 정책: 사용자 기본 할당량 1GB
        quotaService.ensureCanAssignQuotaIncrease(totalQuotaByte);

        User user = User.createUser(
                userId,
                signupDto.tenantSeq(),
                null,
                SignupType.SSO_OIDC,
                userName,
                UserStatus.ACTIVE,
                totalQuotaByte,
                StowbaseConstants.SUPER_ADMIN_USER_SEQ,
                null,
                null,
                null);

        var seatPolicy = licenseService.getSeatPolicy(signupDto.tenantSeq());
        boolean inserted =
                userRepository.insertUserWithSeatCheck(user, seatPolicy.isSeat(), seatPolicy.constrainValue());
        log.info(
                "[OIDC 사용자 등록] userId={}, isSeat={}, constrainValue={}, inserted={}",
                user.getUserId(),
                seatPolicy.isSeat(),
                seatPolicy.constrainValue(),
                inserted);
        if (!inserted) {
            throw ApiRuntimeException.type(UserErrorCode.INSERT_FAIL);
        }
        userRoleService.assignInitialRoles(
                UserRoleAssignmentDto.single(user.getUserSeq(), RoleType.USER, user.getRegisterUserSeq()));

        UserSsoIdentitySaveDto identity = oidcSignupConverter.toUserSsoIdentitySaveDto(signupDto, user.getUserSeq());
        userSsoIdentityService.save(identity);

        // 로그인 토큰·감사에는 방금 INSERT 한 계정을 DTO 로 다시 읽어 넘긴다(같은 트랜잭션 — PK 조회 1회)
        UserDetailData loginIdentity = userFindService.findDetailByUserSeq(user.getUserSeq());
        LoginTokenResult result = loginTokenIssuer.issue(loginIdentity, RoleType.USER);

        return new SignupResult(
                user.getUserSeq(),
                userId,
                userName,
                totalQuotaByte,
                0L,
                List.of(RoleType.USER), // SSO 가입은 USER 1개만 부여(위 assignInitialRoles)
                UserLanguage.AUTO,
                DefaultLandingPage.HOME,
                result.accessToken(),
                result.refreshToken());
    }
}
