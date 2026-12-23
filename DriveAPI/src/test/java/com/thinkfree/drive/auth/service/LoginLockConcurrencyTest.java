package com.thinkfree.drive.auth.service;

import static com.thinkfree.drive.global.utils.PasswordEncoderUtils.ENCODER;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.thinkfree.drive.auth.dto.LoginDto;
import com.thinkfree.drive.auth.exception.AuthErrorCode;
import com.thinkfree.drive.auth.result.AuthLoginResult;
import com.thinkfree.drive.auth.result.LoginResult;
import com.thinkfree.drive.global.exception.ApiRuntimeException;
import com.thinkfree.drive.user.entity.Password;
import com.thinkfree.drive.user.entity.User;
import com.thinkfree.drive.user.enums.RoleType;
import com.thinkfree.drive.user.enums.SignupType;
import com.thinkfree.drive.user.enums.UserStatus;
import com.thinkfree.drive.user.repository.UserRepository;
import com.thinkfree.drive.user.role.entity.UserRole;
import com.thinkfree.drive.user.role.repository.UserRoleRepository;
import com.thinkfree.drive.user.util.LoginLockPolicy;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 같은 계정의 동시 로그인과 실패 잠금.
 * <p>
 * 예전에는 비밀번호를 비교하기 <b>전에</b> 맞든 틀리든 시도를 세고, 맞으면 0 으로 되돌렸다. 되돌리기 전에 들어온 정상 로그인이 쌓여
 * 같은 계정에 맞는 비밀번호를 동시에 5번 넘게 보내면 잠겼다(AUTH_008). 지금은 틀렸을 때만 센다.
 * 로그인을 실제로 커밋하므로 롤백형 ServiceTest 가 아니고, 끝에 지운다.
 */
@SpringBootTest
@ActiveProfiles("test")
@DisplayName("로그인 — 같은 계정 동시 로그인은 잠기지 않고, 틀린 비밀번호 5회면 잠긴다")
class LoginLockConcurrencyTest {

    private static final int TENANT = 1;
    private static final int CONCURRENCY = 20;
    private static final String USER_ID = "login-lock-race@example.com";
    private static final String PW = "LoginLock!race1";
    /** 로그인마다 자기 스레드 — 공용 풀은 워커가 적어 동시에 들어가지 않는다 */
    private static final Executor THREAD_PER_TASK =
            Executors.newThreadPerTaskExecutor(Thread.ofPlatform().daemon().factory());

    @Autowired
    private AuthService authService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private UserRoleRepository userRoleRepository;

    @Autowired
    private TransactionTemplate transactionTemplate;

    @Autowired
    private JdbcTemplate jdbc;

    @BeforeEach
    void setUp() {
        cleanUp();
        transactionTemplate.executeWithoutResult(s -> {
            User user = User.createUser(
                    USER_ID,
                    TENANT,
                    Password.encrypt(PW, ENCODER),
                    SignupType.LOCAL,
                    "로그인 잠금 동시성",
                    UserStatus.ACTIVE,
                    1024L,
                    1,
                    null,
                    null,
                    null);
            userRepository.insertUserWithSeatCheck(user, false, 0);
            userRoleRepository.grant(UserRole.grant(user.getUserSeq(), RoleType.USER, 1));
        });
    }

    @AfterEach
    void cleanUp() {
        String users = "SELECT user_seq FROM tb_user WHERE user_id = ?";
        for (String table : List.of("tb_refresh_token", "tb_user_log", "tb_user_role")) {
            jdbc.update("DELETE FROM " + table + " WHERE user_seq IN (" + users + ")", USER_ID);
        }
        jdbc.update("DELETE FROM tb_user WHERE user_id = ?", USER_ID);
    }

    @Test
    @DisplayName("맞는 비밀번호 20건을 한꺼번에 — 모두 성공하고 실패 횟수는 0")
    void concurrentCorrectLoginsAllSucceed() throws Exception {
        List<CompletableFuture<AuthLoginResult>> results =
                concurrently(() -> authService.login(new LoginDto(USER_ID, PW), TENANT, request()));

        for (CompletableFuture<AuthLoginResult> result : results) {
            assertThat(result.get(30, TimeUnit.SECONDS)).isInstanceOf(LoginResult.class);
        }
        assertThat(failureCount()).isZero();
    }

    @Test
    @DisplayName("틀린 비밀번호 5회면 잠기고, 잠긴 뒤에는 맞는 비밀번호도 ACCOUNT_LOCKED")
    void fiveWrongPasswordsLock() {
        for (int i = 1; i < LoginLockPolicy.MAX_FAILURES; i++) {
            assertThatThrownBy(this::wrongLogin)
                    .isInstanceOf(ApiRuntimeException.class)
                    .hasMessage((i == LoginLockPolicy.MAX_FAILURES - 1
                                    ? AuthErrorCode.LOGIN_FAILURE_WARNING
                                    : AuthErrorCode.LOGIN_FAILED)
                            .getMessage());
        }
        assertThatThrownBy(this::wrongLogin)
                .isInstanceOf(ApiRuntimeException.class)
                .hasMessage(AuthErrorCode.ACCOUNT_LOCKED.getMessage());

        assertThatThrownBy(() -> authService.login(new LoginDto(USER_ID, PW), TENANT, request()))
                .isInstanceOf(ApiRuntimeException.class)
                .hasMessage(AuthErrorCode.ACCOUNT_LOCKED.getMessage());
        assertThat(failureCount()).isEqualTo(LoginLockPolicy.MAX_FAILURES);
    }

    @Test
    @DisplayName("틀린 비밀번호 20건을 한꺼번에 — 실패는 정확히 5까지만 세고 모두 실패한다")
    void concurrentWrongLoginsStopAtLimit() {
        List<CompletableFuture<AuthLoginResult>> results = concurrently(this::wrongLogin);

        for (CompletableFuture<AuthLoginResult> result : results) {
            assertThat(result).failsWithin(30, TimeUnit.SECONDS);
        }
        assertThat(failureCount()).isEqualTo(LoginLockPolicy.MAX_FAILURES);
        assertThatThrownBy(() -> authService.login(new LoginDto(USER_ID, PW), TENANT, request()))
                .isInstanceOf(ApiRuntimeException.class)
                .hasMessage(AuthErrorCode.ACCOUNT_LOCKED.getMessage());
    }

    private AuthLoginResult wrongLogin() {
        return authService.login(new LoginDto(USER_ID, "wrong-" + PW), TENANT, request());
    }

    private static List<CompletableFuture<AuthLoginResult>> concurrently(Supplier<AuthLoginResult> login) {
        CountDownLatch start = new CountDownLatch(1);
        List<CompletableFuture<AuthLoginResult>> results = IntStream.range(0, CONCURRENCY)
                .mapToObj(i -> CompletableFuture.supplyAsync(
                        () -> {
                            awaitQuietly(start);
                            return login.get();
                        },
                        THREAD_PER_TASK))
                .toList();
        start.countDown();
        return results;
    }

    private int failureCount() {
        return jdbc.queryForObject("SELECT login_failure_count FROM tb_user WHERE user_id = ?", Integer.class, USER_ID);
    }

    private static MockHttpServletRequest request() {
        MockHttpServletRequest r = new MockHttpServletRequest();
        r.setRemoteAddr("121.157.114.75");
        return r;
    }

    private static void awaitQuietly(CountDownLatch latch) {
        try {
            latch.await();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }
}
