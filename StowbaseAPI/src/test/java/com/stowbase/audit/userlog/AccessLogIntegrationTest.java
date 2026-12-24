package com.stowbase.audit.userlog;

import static com.stowbase.identity.security.util.PasswordEncoderUtils.ENCODER;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.BDDMockito.given;

import com.stowbase.audit.context.AuditLogContextHolder;
import com.stowbase.audit.userlog.data.UserLogData;
import com.stowbase.audit.userlog.service.UserLogFindService;
import com.stowbase.common.StowbaseFixtures;
import com.stowbase.common.StowbaseIntegrationTest;
import com.stowbase.common.exception.ApiRuntimeException;
import com.stowbase.common.page.request.CursorPagingRequest;
import com.stowbase.common.page.response.CursorPaginationResponse;
import com.stowbase.common.security.TenantContext;
import com.stowbase.identity.adapter.in.web.auth.request.LoginRequest;
import com.stowbase.identity.adapter.in.web.auth.response.LoginResponse;
import com.stowbase.identity.adapter.in.web.auth.usecase.AuthUseCase;
import com.stowbase.identity.application.admin.user.AdminUserUseCase;
import com.stowbase.identity.security.CustomUserDetails;
import com.stowbase.identity.superadmin.token.service.TenantAccessTokenService;
import com.stowbase.identity.user.enums.RoleType;
import com.stowbase.identity.user.service.UserFindService;
import com.stowbase.identity.user.service.UserService;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/** 접속 기록(로그인·로그아웃·비밀번호 변경)은 감사 로그 하나에 쌓이고, 감사 로그를 어디로 보내든 우리 DB 에서 읽는다 */
class AccessLogIntegrationTest {

    @Nested
    @StowbaseIntegrationTest
    @TestPropertySource(properties = "governance.audit.enabled=false")
    class 감사_로그를_DB_에_저장할_때 extends Cases {}

    @Nested
    @StowbaseIntegrationTest
    class 감사_로그를_Governance_로_보낼_때 extends Cases {

        @Test
        void 접속_기록이_아닌_것은_DB_에_남기지_않는다() {
            changePasswordAsAdmin();

            assertThat(jdbc.queryForList("SELECT event_type FROM tb_audit_log", String.class))
                    .containsExactly("USER_PASSWORD_CHANGE");
        }
    }

    abstract static class Cases {

        private static final int TENANT = StowbaseFixtures.DEFAULT_TENANT;
        private static final int ADMIN = 2;
        private static final String PW = "AccessLog!1";

        @Autowired
        AuthUseCase authUseCase;

        @Autowired
        TenantAccessTokenService tenantAccessTokenService;

        @Autowired
        UserService userService;

        @Autowired
        UserFindService userFindService;

        @Autowired
        AdminUserUseCase adminUserUseCase;

        @Autowired
        UserLogFindService userLogFindService;

        @Autowired
        TransactionTemplate tx;

        @Autowired
        JdbcTemplate jdbc;

        private int userSeq;
        private String userId;
        private int otherSeq;

        @BeforeEach
        void setUp() {
            jdbc.update("DELETE FROM tb_audit_log");
            userSeq = newUser();
            otherSeq = newUser();
            userId = jdbc.queryForObject("SELECT user_id FROM tb_user WHERE user_seq = ?", String.class, userSeq);
            TenantContext.set(TENANT);
            var request = new MockHttpServletRequest();
            request.setRemoteAddr("121.157.114.75");
            RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        }

        @AfterEach
        void tearDown() {
            TenantContext.clear();
            SecurityContextHolder.clearContext();
            RequestContextHolder.resetRequestAttributes();
            // 로그인·로그아웃이 커밋한 토큰 — 남기면 토큰 건수를 세는 다른 테스트가 실패한다
            jdbc.update("DELETE FROM tb_refresh_token WHERE user_seq = ?", StowbaseFixtures.SUPER_ADMIN);
            jdbc.update("DELETE FROM tb_blacklist_token WHERE user_seq = ?", userSeq);
            for (String table : List.of("tb_refresh_token", "tb_user_role", "tb_user")) {
                jdbc.update("DELETE FROM " + table + " WHERE user_seq IN (?, ?)", userSeq, otherSeq);
            }
        }

        @Test
        void 로그인부터_로그아웃까지_본인_기록에만_최신순으로_남는다() {
            LoginResponse login = login(PW);
            signInAs(userSeq);
            userService.updatePassword(userSeq, userId, PW, "AccessLog!2");
            authUseCase.logout(login.getAccessToken(), new MockHttpServletRequest());

            assertThat(logs(userSeq, null, 10).getList())
                    .extracting(UserLogData::getActivityType, UserLogData::getActorType)
                    .containsExactly(tuple("LOGOUT", "USER"), tuple("CHANGE_PASSWORD", "USER"), tuple("LOGIN", "USER"));
            assertThat(logs(userSeq, null, 10).getList()).allSatisfy(log -> {
                assertThat(log.getIpAddress()).isEqualTo("121.157.114.75");
                assertThat(log.getRegion()).isEqualTo("South Korea (KR)");
                assertThat(log.getRegisterDate()).isNotNull();
            });
            assertThat(logs(otherSeq, null, 10).getList()).isEmpty();
        }

        @Test
        void 진입_키로_들어온_슈퍼관리자의_로그인도_바로_남는다() {
            authUseCase.loginWithEntryKey(tenantAccessTokenService.issue(StowbaseFixtures.SUPER_ADMIN, TENANT));

            assertThat(logs(StowbaseFixtures.SUPER_ADMIN, null, 10).getList())
                    .extracting(UserLogData::getActivityType)
                    .containsExactly("LOGIN");
            assertThat(AuditLogContextHolder.getAll()).isEmpty();
        }

        @Test
        void 관리자가_바꾼_비밀번호는_대상_계정에_관리자의_일로_남는다() {
            changePasswordAsAdmin();

            assertThat(logs(userSeq, null, 10).getList())
                    .extracting(UserLogData::getActivityType, UserLogData::getActorType)
                    .containsExactly(tuple("CHANGE_PASSWORD", "ADMIN"));
            assertThat(logs(ADMIN, null, 10).getList()).isEmpty();
        }

        @Test
        void 로그인_실패는_접속_기록에_나오지_않는다() {
            assertThatThrownBy(() -> login("wrong")).isInstanceOf(ApiRuntimeException.class);

            assertThat(logs(userSeq, null, 10).getList()).isEmpty();
            assertThat(userFindService.findAuthByUserSeq(userSeq).isFirstLogin())
                    .isTrue();
        }

        @Test
        void 커서로_이어_읽으면_겹치거나_빠지지_않는다() {
            for (int i = 0; i < 3; i++) {
                login(PW);
            }

            var first = logs(userSeq, null, 2);
            var second = logs(userSeq, first.getList().getLast().getUserLogSeq(), 2);

            assertThat(first.getList()).hasSize(2);
            assertThat(second.getList()).hasSize(1);
            assertThat(second.getList().getFirst().getUserLogSeq())
                    .isLessThan(first.getList().getLast().getUserLogSeq());
        }

        @Test
        void 첫_로그인과_비밀번호_변경_여부는_기록이_지워져도_그대로다() {
            assertThat(userFindService.findAuthByUserSeq(userSeq)).satisfies(user -> {
                assertThat(user.isFirstLogin()).isTrue();
                assertThat(user.hasChangedPassword()).isFalse();
            });

            login(PW);
            userService.updatePassword(userSeq, userId, PW, "AccessLog!2");
            jdbc.update("DELETE FROM tb_audit_log");

            assertThat(userFindService.findAuthByUserSeq(userSeq)).satisfies(user -> {
                assertThat(user.isFirstLogin()).isFalse();
                assertThat(user.hasChangedPassword()).isTrue();
            });
        }

        void changePasswordAsAdmin() {
            signInAs(ADMIN);
            adminUserUseCase.updatePasswordByAdmin(userSeq, "AccessLog!2");
        }

        private static void signInAs(int seq) {
            CustomUserDetails details = Mockito.mock(CustomUserDetails.class);
            given(details.getUserSeq()).willReturn(seq);
            SecurityContextHolder.getContext()
                    .setAuthentication(new UsernamePasswordAuthenticationToken(details, null, List.of()));
        }

        /** 화면이 부르는 진입점 — 감사 로그가 도는 경계까지 거쳐야 기록이 실제로 남는지 보인다 */
        private LoginResponse login(String password) {
            return (LoginResponse) authUseCase.login(new LoginRequest(userId, password));
        }

        private CursorPaginationResponse<UserLogData> logs(int accountSeq, Long cursor, int size) {
            return userLogFindService.findMyLogs(accountSeq, new CursorPagingRequest(null, cursor, null, size));
        }

        private int newUser() {
            return tx.execute(s -> {
                int seq = StowbaseFixtures.of(jdbc).user(TENANT, RoleType.USER, "접속 기록");
                jdbc.update("UPDATE tb_user SET enc_pwd = ? WHERE user_seq = ?", ENCODER.encode(PW), seq);
                return seq;
            });
        }
    }
}
