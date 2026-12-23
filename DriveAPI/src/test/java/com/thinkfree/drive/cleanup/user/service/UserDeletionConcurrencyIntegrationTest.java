package com.thinkfree.drive.cleanup.user.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.thinkfree.drive.application.trash.TrashUseCase;
import com.thinkfree.drive.auditlog.enums.EventName;
import com.thinkfree.drive.auditlog.service.ResourceAuditService;
import com.thinkfree.drive.auditlog.service.UserAuditService;
import com.thinkfree.drive.auth.utils.TokenHasher;
import com.thinkfree.drive.cleanup.tenant.service.TenantDeletionService;
import com.thinkfree.drive.common.DriveFixtures;
import com.thinkfree.drive.common.DriveIntegrationTest;
import com.thinkfree.drive.global.exception.ApiRuntimeException;
import com.thinkfree.drive.global.security.CustomUserDetails;
import com.thinkfree.drive.global.security.TenantContext;
import com.thinkfree.drive.resource.data.ResourceIdentity;
import com.thinkfree.drive.resource.dto.file.FileUploadDto;
import com.thinkfree.drive.resource.dto.folder.FolderUploadDto;
import com.thinkfree.drive.resource.service.ResourceService;
import com.thinkfree.drive.tenant.cache.HostTenantCache;
import com.thinkfree.drive.upload.session.repository.UploadLockRepository;
import com.thinkfree.drive.upload.session.service.UploadCommitService;
import com.thinkfree.drive.user.admin.service.AdminUserService;
import com.thinkfree.drive.user.dto.UserUpdateDto;
import com.thinkfree.drive.user.enums.DefaultLandingPage;
import com.thinkfree.drive.user.enums.RoleType;
import com.thinkfree.drive.user.enums.UserLanguage;
import com.thinkfree.drive.user.exception.UserErrorCode;
import com.thinkfree.drive.user.service.UserService;
import com.thinkfree.drive.user.token.repository.PasswordResetTokenRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 사용자 영구 삭제·테넌트 삭제가 그 사용자의 업로드와 겹칠 때. 업로드 커밋은 사용자 행 → 파일 행 순서로 잠근다(as-built §4).
 * 삭제가 파일 행부터 지우면 서로 기다려 교착이 되고, 모아 둔 스토리지 키에 없는 새 파일이 남는다.
 * 실제 커밋이 필요해 Testcontainers 에 커밋하고 끝에 지운다.
 */
@DriveIntegrationTest
@DisplayName("사용자·테넌트 삭제와 업로드 동시 실행")
class UserDeletionConcurrencyIntegrationTest {

    enum Deletion {
        USER,
        TENANT
    }

    /** 삭제와 겹치면 안 되는 계정 변경과, 그 변경이 가능한 처음 상태 */
    enum AccountChange {
        RESTORE("PENDING_DELETE"),
        WITHDRAW("ACTIVE"),
        DEACTIVATE("ACTIVE"),
        ACTIVATE("INACTIVE"),
        UPDATE_PROFILE("ACTIVE");

        private final String from;

        AccountChange(String from) {
            this.from = from;
        }
    }

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PlatformTransactionManager txManager;

    @Autowired
    private HostTenantCache hostTenantCache;

    @Autowired
    private UserPermanentDeletionService userDeletion;

    @Autowired
    private TenantDeletionService tenantDeletion;

    @Autowired
    private UploadLockRepository uploadLocks;

    @Autowired
    private UploadCommitService uploadCommit;

    @Autowired
    private ResourceService resources;

    @Autowired
    private UserService users;

    @MockitoSpyBean
    private PasswordResetTokenRepository resetTokens;

    @Autowired
    private AdminUserService adminUsers;

    @Autowired
    private TrashUseCase trash;

    @MockitoBean
    private UserAuditService audit;

    @MockitoBean
    private ResourceAuditService resourceAudit;

    private final ExecutorService pool = Executors.newSingleThreadExecutor();
    private TransactionTemplate tx;
    private int tenant;
    private int user;
    private long file;

    @BeforeEach
    void setUp() {
        tx = new TransactionTemplate(txManager);
        tx.executeWithoutResult(status -> {
            tenant = jdbc.queryForObject(
                    "INSERT INTO tb_tenant (tenant_name, tenant_type, user_mode, status, login_type, register_user_seq) "
                            + "VALUES ('삭제 동시성', 'SYSTEM_MANAGED', 'MULTI', 'ACTIVE', 'LOCAL', ?) RETURNING tenant_seq",
                    Integer.class,
                    DriveFixtures.SUPER_ADMIN);
            var fixtures = DriveFixtures.of(jdbc);
            user = fixtures.user(tenant, RoleType.USER, "삭제될 사용자");
            jdbc.update("UPDATE tb_user SET total_quota_byte = 1000 WHERE user_seq = ?", user);
            file = fixtures.file(user, null, "before.txt");
        });
    }

    @AfterEach
    void cleanUp() {
        pool.shutdownNow();
        for (String table : new String[] {
            "tb_resource",
            "tb_trash",
            "tb_pinned_folder",
            "tb_password_reset_token",
            "tb_user_log",
            "tb_user_role",
            "tb_user"
        }) {
            jdbc.update("DELETE FROM " + table + " WHERE user_seq = ?", user);
        }
        jdbc.update("DELETE FROM tb_storage_deletion WHERE storage_key LIKE ?", keyPrefix() + "%");
        jdbc.update("DELETE FROM tb_tenant WHERE tenant_seq = ?", tenant);
        hostTenantCache.invalidateAll();
    }

    @ParameterizedTest
    @EnumSource
    @DisplayName("업로드가 사용자 행을 잠근 사이 삭제가 시작돼도 교착 없이 둘 다 끝난다")
    void noDeadlockWithVersionUpload(Deletion deletion) throws Exception {
        Future<?> deleting = tx.execute(status -> {
            uploadLocks.lockUser(user);
            Future<?> started = startAndAwaitBlocked(deletion);
            jdbc.update("UPDATE tb_resource SET size_byte = 20 WHERE user_seq = ? AND resource_seq = ?", user, file);
            return started;
        });

        deleting.get(20, TimeUnit.SECONDS);
        assertDeleted();
    }

    @ParameterizedTest
    @EnumSource
    @DisplayName("삭제가 기다리는 사이 커밋된 새 파일·프로필 이미지도 함께 정리된다")
    void fileCommittedWhileWaitingIsCleaned(Deletion deletion) throws Exception {
        String key = keyPrefix() + UUID.randomUUID();
        String profileKey = keyPrefix() + "profile";
        Future<?> deleting = tx.execute(status -> {
            uploadLocks.lockUser(user);
            Future<?> started = startAndAwaitBlocked(deletion);
            long added = DriveFixtures.of(jdbc).file(user, null, "during.txt");
            jdbc.update(
                    "UPDATE tb_resource SET resource_save_name = ? WHERE user_seq = ? AND resource_seq = ?",
                    key,
                    user,
                    added);
            jdbc.update("UPDATE tb_user SET profile_image_key = ? WHERE user_seq = ?", profileKey, user);
            return started;
        });

        deleting.get(20, TimeUnit.SECONDS);
        assertDeleted();
        assertThat(count("tb_storage_deletion WHERE storage_key = ?", key)).isOne();
        assertThat(count("tb_storage_deletion WHERE storage_key = ?", profileKey))
                .isOne();
    }

    @Test
    @DisplayName("비밀번호 재설정과 삭제가 겹쳐도 교착 없이 둘 다 끝난다")
    void noDeadlockWithPasswordReset() throws Exception {
        String token = "reset-" + UUID.randomUUID();
        jdbc.update(
                "INSERT INTO tb_password_reset_token (user_seq, token_hash, issued_date, expiration_date, register_date) "
                        + "VALUES (?, ?, now(), now() + interval '1 hour', now())",
                user,
                TokenHasher.hash(token));
        // 토큰 소비 직후·비밀번호 UPDATE 전에 삭제가 사용자 행을 잡으려 하게 한다
        Future<?>[] deleting = new Future<?>[1];
        doAnswer(call -> {
                    Object deleted = call.callRealMethod();
                    deleting[0] = startAndAwaitBlocked(Deletion.USER);
                    return deleted;
                })
                .when(resetTokens)
                .deleteByTokenHash(any());

        TenantContext.set(tenant);
        try {
            users.resetPasswordByToken(token, "Changed-1234!", new MockHttpServletRequest());
        } finally {
            TenantContext.clear();
        }

        deleting[0].get(20, TimeUnit.SECONDS);
        assertDeleted();
    }

    @ParameterizedTest
    @EnumSource(Deletion.class)
    @DisplayName("고정된 폴더를 휴지통으로 보내는 중에 삭제가 시작돼도 교착 없이 둘 다 끝난다")
    void noDeadlockWithFolderTrash(Deletion deletion) throws Exception {
        long folder = tx.execute(status -> DriveFixtures.of(jdbc).folder(user, null, "pinned"));
        jdbc.update(
                "INSERT INTO tb_pinned_folder (user_seq, resource_seq, shared_by_user_seq) VALUES (?, ?, ?)",
                user,
                folder,
                user);
        // 감사 기록 시점 = 폴더 행을 잠근 뒤, 고정 행을 지우기 전
        Future<?>[] deleting = new Future<?>[1];
        doAnswer(call -> {
                    deleting[0] = startAndAwaitBlocked(deletion);
                    return null;
                })
                .when(resourceAudit)
                .record(any(EventName.class), any(ResourceIdentity.class), any());

        asLoginUser(() -> trash.moveFolderToTrash(folder, user));

        deleting[0].get(20, TimeUnit.SECONDS);
        assertDeleted();
    }

    @ParameterizedTest
    @EnumSource
    @DisplayName("삭제가 끝나기를 기다린 계정 변경은 실패하고, 삭제된 계정을 되살리거나 고치지 않는다")
    void accountChangeCannotReviveDeletedUser(AccountChange change) {
        jdbc.update("UPDATE tb_user SET status = ? WHERE user_seq = ?", change.from, user);

        Future<?> changing = tx.execute(status -> {
            userDeletion.deleteUserDirectly(user, DriveFixtures.SUPER_ADMIN);
            return startAndAwaitBlocked(() -> apply(change));
        });

        assertThatThrownBy(() -> changing.get(20, TimeUnit.SECONDS)).hasCauseInstanceOf(ApiRuntimeException.class);
        assertDeleted();
        assertThat(count("tb_user WHERE user_seq = ? AND phone_number IS NULL", user))
                .isOne();
    }

    @Test
    @DisplayName("다른 작업이 프로필 이미지를 바꾸기를 기다린 본인 정보 수정은 새 이미지를 되돌리지 않는다")
    void profileUpdateKeepsImageChangedWhileWaiting() throws Exception {
        String profileKey = keyPrefix() + "profile";
        Future<?> changing = tx.execute(status -> {
            jdbc.update("UPDATE tb_user SET profile_image_key = ? WHERE user_seq = ?", profileKey, user);
            return startAndAwaitBlocked(() -> apply(AccountChange.UPDATE_PROFILE));
        });

        changing.get(20, TimeUnit.SECONDS);
        assertThat(count("tb_user WHERE phone_number IS NOT NULL AND profile_image_key = ?", profileKey))
                .isOne();
    }

    @Test
    @DisplayName("여러 사용자는 요청·저장 순서와 상관없이 번호 순으로 잠근다")
    void locksUsersInSeqOrder() throws Exception {
        int later = tx.execute(status -> DriveFixtures.of(jdbc).user(tenant, RoleType.USER, "번호가 큰 사용자"));
        // 번호가 작은 행을 다시 써서 저장 위치를 뒤로 보낸다 — ORDER BY 가 없으면 큰 번호부터 잠근다
        jdbc.update("UPDATE tb_user SET user_name = '뒤로' WHERE user_seq = ?", user);
        try {
            Future<?> locking = tx.execute(status -> {
                uploadLocks.lockUser(user);
                Future<?> started = startAndAwaitBlocked(() -> users.lockUsersBySeqList(List.of(later, user)));
                assertThat(jdbc.queryForList(
                                "SELECT user_seq FROM tb_user WHERE user_seq = ? FOR UPDATE NOWAIT", later))
                        .hasSize(1);
                return started;
            });
            locking.get(20, TimeUnit.SECONDS);
        } finally {
            jdbc.update("DELETE FROM tb_user_role WHERE user_seq = ?", later);
            jdbc.update("DELETE FROM tb_user WHERE user_seq = ?", later);
        }
    }

    private void apply(AccountChange change) {
        int admin = DriveFixtures.SUPER_ADMIN;
        switch (change) {
            case RESTORE -> adminUsers.restoreUser(user);
            case WITHDRAW -> users.withdraw(user, Instant.now(), Instant.now());
            case DEACTIVATE -> users.deactivateUser(admin, user);
            case ACTIVATE -> users.activateUser(admin, user, tenant, false, 0);
            case UPDATE_PROFILE ->
                users.updateCurrentUser(
                        user,
                        new UserUpdateDto("01012345678", UserLanguage.KO, null, DefaultLandingPage.HOME, "KR", false));
        }
    }

    /** 로그아웃은 토큰 행 삭제 → tb_user_log 추가(FK 로 사용자 행 KEY SHARE) 순서다 — 삭제가 사용자 행을 FOR UPDATE 로 잡으면 교착이 된다 */
    @Test
    @DisplayName("삭제가 쥔 사용자 행 잠금은 그 사용자를 참조하는 기록 추가를 막지 않는다")
    void userLockAllowsReferencingInserts() throws Exception {
        Integer found = tx.execute(status -> {
            users.lockUsersBySeqList(List.of(user));
            try {
                return pool.submit(() -> tx.execute(other -> jdbc.queryForObject(
                                "SELECT user_seq FROM tb_user WHERE user_seq = ? FOR KEY SHARE NOWAIT",
                                Integer.class,
                                user)))
                        .get(10, TimeUnit.SECONDS);
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        });

        assertThat(found).isEqualTo(user);
    }

    @Test
    @DisplayName("삭제가 끝난 사용자에게는 폴더를 만들지 않는다")
    void noFolderForDeletedUser() {
        userDeletion.deleteUserDirectly(user, DriveFixtures.SUPER_ADMIN);
        var folder = FolderUploadDto.builder()
                .userSeq(user)
                .ownerSeq(user)
                .baseFolderName("late")
                .originalFolderName("late")
                .build();

        asLoginUser(() -> assertUserNotFound(() -> resources.saveFolderWithCopyCheck(folder)));
        assertDeleted();
    }

    @Test
    @DisplayName("삭제가 끝난 사용자에게는 업로드를 커밋하지 않는다")
    void noUploadForDeletedUser() {
        userDeletion.deleteUserDirectly(user, DriveFixtures.SUPER_ADMIN);
        var upload = FileUploadDto.builder()
                .userSeq(user)
                .ownerSeq(user)
                .originalFileName("late.txt")
                .fileSize(1L)
                .build();

        assertUserNotFound(
                () -> uploadCommit.commitDuplicate(UUID.randomUUID(), keyPrefix() + "late", upload, user, null));
        assertDeleted();
    }

    /** 등록자(NOT NULL)는 Auditing 이 로그인 사용자에서 채운다 */
    private void asLoginUser(Runnable action) {
        CustomUserDetails login = mock(CustomUserDetails.class);
        when(login.getUserSeq()).thenReturn(user);
        SecurityContextHolder.getContext()
                .setAuthentication(new UsernamePasswordAuthenticationToken(login, null, List.of()));
        try {
            action.run();
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    private static void assertUserNotFound(ThrowingCallable action) {
        assertThatThrownBy(action)
                .isInstanceOfSatisfying(
                        ApiRuntimeException.class,
                        e -> assertThat(e.getCode()).isEqualTo(UserErrorCode.USER_NOT_FOUND));
    }

    /** 삭제를 다른 스레드에서 시작하고, 이 트랜잭션이 쥔 잠금을 기다리기 시작하면 돌아온다 */
    private Future<?> startAndAwaitBlocked(Deletion deletion) {
        return startAndAwaitBlocked(() -> {
            if (deletion == Deletion.USER) {
                userDeletion.deleteUserDirectly(user, DriveFixtures.SUPER_ADMIN);
            } else {
                tenantDeletion.deleteTenant(tenant, DriveFixtures.SUPER_ADMIN);
            }
        });
    }

    private Future<?> startAndAwaitBlocked(Runnable action) {
        int blocker = jdbc.queryForObject("SELECT pg_backend_pid()", Integer.class);
        Future<?> started = pool.submit(action);
        // 같은 스레드에서 확인해야 이 트랜잭션의 커넥션을 쓴다
        await().pollInSameThread()
                .atMost(Duration.ofSeconds(10))
                .until(() -> started.isDone()
                        || count("pg_stat_activity WHERE ? = ANY(pg_blocking_pids(pid))", blocker) > 0);
        assertThat(started).as("이 트랜잭션을 기다려야 한다").isNotDone();
        return started;
    }

    private void assertDeleted() {
        assertThat(count("tb_resource WHERE user_seq = ?", user)).isZero();
        assertThat(count("tb_user WHERE user_seq = ? AND status = 'DELETED'", user))
                .isOne();
    }

    private int count(String fromWhere, Object arg) {
        return jdbc.queryForObject("SELECT count(*) FROM " + fromWhere, Integer.class, arg);
    }

    private String keyPrefix() {
        return "user-deletion-test/" + user + "/";
    }
}
