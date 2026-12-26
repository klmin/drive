package com.stowbase.drive.application.share;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.stowbase.common.StowbaseFixtures;
import com.stowbase.common.StowbaseFixtures.Perm;
import com.stowbase.common.StowbaseIntegrationTest;
import com.stowbase.common.exception.ApiRuntimeException;
import com.stowbase.common.exception.ErrorCode;
import com.stowbase.common.security.TenantContext;
import com.stowbase.drive.application.resource.ResourceUseCase;
import com.stowbase.drive.application.resource.command.ResourceMoveCommand;
import com.stowbase.drive.application.share.command.ShareSaveCommand;
import com.stowbase.drive.application.share.command.ShareTargetItemCommand;
import com.stowbase.drive.application.share.command.ShareTargetReplaceCommand;
import com.stowbase.drive.application.share.command.ShareUpdateCommand;
import com.stowbase.drive.application.trash.TrashUseCase;
import com.stowbase.drive.permission.enums.PermissionErrorCode;
import com.stowbase.drive.postprocess.orchestrator.PostProcessingOrchestratorRetry;
import com.stowbase.drive.postprocess.orchestrator.dto.PostProcessMoveDto;
import com.stowbase.drive.resource.audit.ResourceAuditService;
import com.stowbase.drive.resource.enums.ResourceType;
import com.stowbase.drive.resource.exception.ResourceErrorCode;
import com.stowbase.drive.share.enums.ShareCleanupAction;
import com.stowbase.drive.share.enums.ShareType;
import com.stowbase.drive.share.exception.ShareErrorCode;
import com.stowbase.drive.storage.config.S3BucketInitializer;
import com.stowbase.drive.storage.service.StorageService;
import com.stowbase.identity.security.CustomUserDetails;
import com.stowbase.identity.user.enums.RoleType;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 공유 쓰기(등록·대상 교체·해제)끼리, 그리고 이동·영구 삭제와 겹칠 때. 앞 요청이 쓰고 커밋하기 전에 다른 스레드에서 뒤 요청을 시작한다.
 * 공유 쓰기가 소유자 사용자 행을 먼저 잠그면 뒤 요청은 앞 커밋을 기다린 뒤 읽고, 잠그지 않으면 옛 값으로 판단해 먼저 끝난다.
 * 실제 커밋이 필요해 Testcontainers 에 커밋하고 끝에 지운다.
 */
@StowbaseIntegrationTest
@DisplayName("공유 쓰기 동시 실행")
class ShareWriteConcurrencyIntegrationTest {

    static final int TENANT = StowbaseFixtures.DEFAULT_TENANT;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    PlatformTransactionManager txManager;

    @Autowired
    ShareUseCase shares;

    @Autowired
    ShareTargetUseCase shareTargets;

    @Autowired
    ResourceUseCase resources;

    @Autowired
    TrashUseCase trash;

    // 이름·종류를 TrashConcurrencyIntegrationTest 등과 똑같이 둔다 — 다르면 스프링 컨텍스트가 하나 더 떠 테스트 JVM 힙이 모자란다
    @MockitoBean
    ResourceAuditService audit;

    @MockitoBean
    StorageService storage;

    @MockitoBean
    S3BucketInitializer bucketInitializer;

    @MockitoBean
    PostProcessingOrchestratorRetry postprocessing;

    final ExecutorService pool = Executors.newSingleThreadExecutor();
    TransactionTemplate tx;
    int owner;
    int first;
    int second;
    int third;
    long folder;
    long file;
    long share;

    @BeforeEach
    void setUp() {
        tx = new TransactionTemplate(txManager);
        tx.executeWithoutResult(status -> {
            var fixtures = StowbaseFixtures.of(jdbc);
            owner = fixtures.user(TENANT, RoleType.USER, "소유자");
            first = fixtures.user(TENANT, RoleType.USER, "대상1");
            second = fixtures.user(TENANT, RoleType.USER, "대상2");
            third = fixtures.user(TENANT, RoleType.USER, "대상3");
            folder = fixtures.folder(owner, null, "folder");
            file = fixtures.file(owner, null, "shared.txt");
            share = fixtures.share(owner, file, ShareType.SPECIFIC_USERS, Perm.VIEW);
            fixtures.shareTarget(owner, share, file, first, Perm.VIEW);
        });
        login();
    }

    @AfterEach
    void cleanUp() {
        pool.shutdownNow();
        jdbc.update("DELETE FROM tb_share_target WHERE shared_by_user_seq = ?", owner);
        for (String table : List.of("tb_share", "tb_trash", "tb_resource")) {
            jdbc.update("DELETE FROM " + table + " WHERE user_seq = ?", owner);
        }
        for (int user : List.of(owner, first, second, third)) {
            jdbc.update("DELETE FROM tb_user_role WHERE user_seq = ?", user);
            jdbc.update("DELETE FROM tb_user WHERE user_seq = ?", user);
        }
        logout();
    }

    @Test
    @DisplayName("대상 교체 둘이 겹치면 나중 요청의 목록만 남는다")
    void concurrentReplace_lastOneWins() throws Exception {
        Throwable late = overlap(() -> replaceTargets(first, second), () -> replaceTargets(first, third));

        assertThat(late).isNull();
        assertThat(targetsOf(file)).containsExactlyInAnyOrder(first, third);
    }

    @Test
    @DisplayName("공유 권한을 회수당하는 사람의 대상 교체가 겹쳐도 자기를 되살리지 못한다")
    void replaceByRevokedTarget_isRejected() throws Exception {
        jdbc.update("UPDATE tb_share_target SET can_share = 'Y' WHERE shared_by_user_seq = ?", owner);

        Throwable late = overlap(
                () -> replaceTargets(second),
                () -> shareTargets.replaceShareTargets(
                        share, new ShareTargetReplaceCommand(owner, items(first), null), first, "first", "first"));

        assertThat(code(late)).as("권한이 회수된 요청은 실패").isInstanceOf(PermissionErrorCode.class);
        assertThat(targetsOf(file)).containsExactly(second);
    }

    @Test
    @DisplayName("공유 해제와 대상 교체가 겹치면 공유 없는 대상 행이 남지 않는다")
    void replaceDuringUnshare_leavesNoOrphanTarget() throws Exception {
        Throwable late = overlap(() -> shares.delete(share, owner, "owner"), () -> replaceTargets(first, second));

        assertThat(code(late)).as("해제된 공유의 대상 교체는 실패").isEqualTo(ShareErrorCode.NOT_FOUND);
        assertThat(targetsOf(file)).isEmpty();
    }

    @Test
    @DisplayName("영구 삭제 중인 파일에 공유를 등록하면 없는 파일의 공유가 남지 않는다")
    void shareDuringPermanentDelete_leavesNoOrphanShare() throws Exception {
        long target = tx.execute(status -> StowbaseFixtures.of(jdbc).file(owner, null, "deleted.txt"));

        Throwable late = overlap(
                () -> trash.deleteActivePermanently(target, owner, "owner", ResourceType.FILE), () -> share(target));

        assertThat(code(late)).as("지워진 파일의 공유 등록은 실패").isEqualTo(ResourceErrorCode.NOT_FOUND);
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM tb_share WHERE user_seq = ? AND resource_seq = ?",
                        Integer.class,
                        owner,
                        target))
                .isZero();
    }

    @Test
    @DisplayName("공유 중인 폴더로 공유된 파일을 옮기면, 폴더 공유가 막 등록되던 중이어도 파일의 공유를 정리한다")
    void moveIntoFolderBeingShared_cleansUpNestedShare() throws Exception {
        Throwable late = overlap(
                () -> share(folder),
                () -> resources.moveFile(file, new ResourceMoveCommand(null, null, folder), owner, "owner"));

        assertThat(late).isNull();
        var moved = ArgumentCaptor.forClass(PostProcessMoveDto.class);
        verify(postprocessing).processMoveAndNotify(moved.capture());
        assertThat(moved.getValue().shareCleanupAction()).isEqualTo(ShareCleanupAction.DELETE_SPECIFIC_SHARE);
    }

    @Test
    @DisplayName("대상 교체와 공유 수정이 겹치면 나중 요청의 목록만 남는다")
    void updateDuringReplace_lastOneWins() throws Exception {
        Throwable late = overlap(
                () -> replaceTargets(first, second),
                () -> shares.update(
                        share,
                        new ShareUpdateCommand(
                                ShareType.SPECIFIC_USERS, true, false, false, false, false, items(first, third), null),
                        owner,
                        "owner",
                        "owner"));

        assertThat(late).isNull();
        assertThat(targetsOf(file)).containsExactlyInAnyOrder(first, third);
    }

    @Test
    @DisplayName("공유 중인 폴더로 공유된 폴더를 옮길 때도 옮긴 폴더의 공유를 정리한다")
    void moveSharedFolderIntoFolderBeingShared_cleansUpNestedShare() throws Exception {
        long nested = tx.execute(status -> {
            var fixtures = StowbaseFixtures.of(jdbc);
            long seq = fixtures.folder(owner, null, "nested");
            fixtures.shareWith(owner, seq, first, Perm.VIEW);
            return seq;
        });

        Throwable late = overlap(
                () -> share(folder),
                () -> resources.moveFolder(nested, new ResourceMoveCommand(null, null, folder), owner, "owner"));

        assertThat(late).isNull();
        var moved = ArgumentCaptor.forClass(PostProcessMoveDto.class);
        verify(postprocessing).processMoveAndNotify(moved.capture());
        assertThat(moved.getValue().shareCleanupAction()).isEqualTo(ShareCleanupAction.DELETE_SPECIFIC_SHARE);
    }

    // ------------------------------------------------------------------ 도우미

    /** 등록자·수정자 감사 컬럼을 로그인 사용자로 채운다 */
    void login() {
        var user = mock(CustomUserDetails.class);
        when(user.getUserSeq()).thenReturn(owner);
        when(user.getUsername()).thenReturn("owner");
        TenantContext.set(TENANT);
        SecurityContextHolder.getContext()
                .setAuthentication(new UsernamePasswordAuthenticationToken(
                        user, null, List.of(new SimpleGrantedAuthority("ROLE_USER"))));
    }

    static void logout() {
        TenantContext.clear();
        SecurityContextHolder.clearContext();
    }

    static ErrorCode code(Throwable t) {
        return t instanceof ApiRuntimeException api ? api.getCode() : null;
    }

    /** 앞 요청이 쓰고 커밋하기 전에 뒤 요청을 시작한다. 뒤 요청이 막히거나 끝나면 앞을 커밋한다. @return 뒤 요청의 예외(성공이면 null) */
    Throwable overlap(Runnable earlier, Runnable later) throws Exception {
        Future<Throwable> late = tx.execute(status -> {
            earlier.run();
            int holder = jdbc.queryForObject("SELECT pg_backend_pid()", Integer.class);
            Future<Throwable> started = pool.submit(() -> {
                login();
                try {
                    later.run();
                    return null;
                } catch (Throwable t) {
                    return t;
                } finally {
                    logout();
                }
            });
            await().atMost(Duration.ofSeconds(10)).until(() -> started.isDone() || blocksSomeone(holder));
            return started;
        });
        return late.get(20, TimeUnit.SECONDS);
    }

    boolean blocksSomeone(int holder) {
        return jdbc.queryForObject(
                        "SELECT count(*) FROM pg_stat_activity WHERE ? = ANY (pg_blocking_pids(pid))",
                        Integer.class,
                        holder)
                > 0;
    }

    void replaceTargets(Integer... users) {
        shareTargets.replaceShareTargets(
                share, new ShareTargetReplaceCommand(null, items(users), null), owner, "owner", "owner");
    }

    void share(long resourceSeq) {
        shares.save(
                new ShareSaveCommand(
                        resourceSeq, ShareType.SPECIFIC_USERS, null, null, null, null, null, items(second), null),
                owner,
                "owner",
                "owner");
    }

    static List<ShareTargetItemCommand> items(Integer... users) {
        return Arrays.stream(users)
                .map(user -> new ShareTargetItemCommand(user, true, false, false, false, false, false))
                .toList();
    }

    List<Integer> targetsOf(long resourceSeq) {
        return jdbc.queryForList(
                "SELECT user_seq FROM tb_share_target WHERE shared_by_user_seq = ? AND resource_seq = ?",
                Integer.class,
                owner,
                resourceSeq);
    }
}
