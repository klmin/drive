package com.thinkfree.drive.auth.service;

import static com.thinkfree.drive.global.utils.PasswordEncoderUtils.ENCODER;
import static org.assertj.core.api.Assertions.assertThat;

import com.thinkfree.drive.auth.dto.LoginDto;
import com.thinkfree.drive.auth.result.AuthLoginResult;
import com.thinkfree.drive.auth.result.LoginResult;
import com.thinkfree.drive.user.entity.Password;
import com.thinkfree.drive.user.entity.User;
import com.thinkfree.drive.user.enums.RoleType;
import com.thinkfree.drive.user.enums.SignupType;
import com.thinkfree.drive.user.enums.UserStatus;
import com.thinkfree.drive.user.repository.UserRepository;
import com.thinkfree.drive.user.role.entity.UserRole;
import com.thinkfree.drive.user.role.repository.UserRoleRepository;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 동시 로그인이 DB 커넥션 풀보다 많아도 모두 성공해야 한다.
 * <p>
 * 예전 로그인은 트랜잭션(연결 1개)을 연 채로 시도 수 세기를 새 트랜잭션(연결 1개 더)으로 불렀다. 동시 로그인이 풀 크기를 넘으면
 * 바깥 트랜잭션들이 연결을 모두 쥔 채 두 번째 연결을 서로 기다리다 연결 대기 시간 초과(기본 30초)로 실패했다(2026-12-10 다운로드 측정 중 발견).
 * 로그인마다 다른 계정을 쓴다 — 같은 계정 동시 로그인은 {@link LoginLockConcurrencyTest}.
 * 로그인을 실제로 커밋하므로 롤백형 ServiceTest 가 아니고, 끝에 지운다.
 */
@SpringBootTest
@ActiveProfiles("test")
@DisplayName("로그인 — 동시 로그인이 DB 커넥션 풀보다 많아도 모두 성공")
class LoginConnectionPoolConcurrencyTest {

    private static final int TENANT = 1;
    private static final String ID_PREFIX = "login-pool-race-";
    private static final String PW = "LoginPool!race1";
    /** 로그인마다 자기 스레드 — 공용 풀은 워커가 적어 동시에 들어가지 않는다 */
    private static final Executor THREAD_PER_TASK =
            Executors.newThreadPerTaskExecutor(Thread.ofPlatform().daemon().factory());

    @Value("${spring.datasource.hikari.maximum-pool-size}")
    private int poolSize;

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

    private List<String> userIds;

    @BeforeEach
    void setUp() {
        cleanUp();
        userIds = IntStream.range(0, poolSize * 3)
                .mapToObj(i -> ID_PREFIX + i + "@example.com")
                .toList();
        String encPwd = Password.encrypt(PW, ENCODER).getValue();
        transactionTemplate.executeWithoutResult(s -> userIds.forEach(userId -> {
            User user = User.createUser(
                    userId,
                    TENANT,
                    Password.of(encPwd),
                    SignupType.LOCAL,
                    "로그인 동시성",
                    UserStatus.ACTIVE,
                    1024L,
                    1,
                    null,
                    null,
                    null);
            userRepository.insertUserWithSeatCheck(user, false, 0);
            userRoleRepository.grant(UserRole.grant(user.getUserSeq(), RoleType.USER, 1));
        }));
    }

    @AfterEach
    void cleanUp() {
        String users = "SELECT user_seq FROM tb_user WHERE user_id LIKE ?";
        for (String table : List.of("tb_refresh_token", "tb_user_log", "tb_user_role")) {
            jdbc.update("DELETE FROM " + table + " WHERE user_seq IN (" + users + ")", ID_PREFIX + "%");
        }
        jdbc.update("DELETE FROM tb_user WHERE user_id LIKE ?", ID_PREFIX + "%");
    }

    @Test
    @DisplayName("풀의 세 배 계정이 한꺼번에 로그인 — 모두 성공하고 실패 횟수는 0")
    void loginsBeyondPoolSize() throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        List<CompletableFuture<AuthLoginResult>> results = userIds.stream()
                .map(userId -> CompletableFuture.supplyAsync(
                        () -> {
                            awaitQuietly(start);
                            return authService.login(new LoginDto(userId, PW), TENANT, request());
                        },
                        THREAD_PER_TASK))
                .toList();
        start.countDown();

        for (CompletableFuture<AuthLoginResult> result : results) {
            assertThat(result.get(20, TimeUnit.SECONDS)).isInstanceOf(LoginResult.class);
        }
        assertThat(jdbc.queryForObject(
                        "SELECT COALESCE(SUM(login_failure_count), 0) FROM tb_user WHERE user_id LIKE ?",
                        Integer.class,
                        ID_PREFIX + "%"))
                .isZero();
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
