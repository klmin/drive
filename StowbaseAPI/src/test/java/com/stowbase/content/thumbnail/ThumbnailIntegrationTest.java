package com.stowbase.content.thumbnail;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;

import com.stowbase.common.StowbaseFixtures;
import com.stowbase.common.StowbaseIntegrationTest;
import com.stowbase.common.TestKafkaContainer;
import com.stowbase.common.outbox.model.OutboxEvent;
import com.stowbase.common.outbox.service.OutboxAppender;
import com.stowbase.content.malware.model.MalwareScan;
import com.stowbase.content.malware.model.MalwareScanStatus;
import com.stowbase.content.malware.repository.MalwareScanRepository;
import com.stowbase.content.render.RenderProcessException;
import com.stowbase.content.thumbnail.model.Thumbnail;
import com.stowbase.content.thumbnail.model.ThumbnailStatus;
import com.stowbase.content.thumbnail.render.ThumbnailRenderer;
import com.stowbase.content.thumbnail.repository.ThumbnailRepository;
import com.stowbase.content.thumbnail.service.ThumbnailGenerator;
import com.stowbase.content.thumbnail.service.ThumbnailStorage;
import com.stowbase.drive.application.file.FileThumbnailUseCase;
import com.stowbase.drive.application.file.command.FileDownloadCommand;
import com.stowbase.drive.cleanup.storage.service.StorageDeletionProcessor;
import com.stowbase.drive.cleanup.storage.service.StorageDeletionService;
import com.stowbase.drive.storage.service.StorageService;
import com.stowbase.identity.user.enums.RoleType;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.kafka.KafkaContainer;

/** 썸네일 E2E — 업로드·조회 → outbox → relay → Kafka → 스토리지. 삭제 대기열과의 짝도 본다 */
@StowbaseIntegrationTest
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class ThumbnailIntegrationTest {

    private static final Duration WAIT = Duration.ofSeconds(30);

    static final KafkaContainer KAFKA = TestKafkaContainer.create();

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        KAFKA.start();
        registry.add("spring.kafka.bootstrap-servers", KAFKA::getBootstrapServers);
        registry.add("spring.kafka.admin.auto-create", () -> "true");
        registry.add("stowbase.thumbnail.worker.enabled", () -> "true");
        registry.add("stowbase.thumbnail.topic.partitions", () -> "1");
        registry.add("stowbase.outbox.relay-interval", () -> "200ms");
    }

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    TransactionTemplate tx;

    @Autowired
    OutboxAppender outboxAppender;

    @MockitoSpyBean
    StorageService storageService;

    @Autowired
    StorageDeletionService storageDeletionService;

    @Autowired
    StorageDeletionProcessor storageDeletionProcessor;

    @Autowired
    ThumbnailRepository repository;

    @Autowired
    ThumbnailGenerator generator;

    @MockitoSpyBean
    ThumbnailRenderer renderer;

    @Autowired
    FileThumbnailUseCase useCase;

    @Autowired
    MalwareScanRepository malwareScanRepository;

    private final List<String> storageKeys = new ArrayList<>();
    private int user;

    @BeforeAll
    void setUp() {
        user = tx.execute(
                s -> StowbaseFixtures.of(jdbc).user(StowbaseFixtures.DEFAULT_TENANT, RoleType.USER, "thumbnail"));
    }

    @AfterAll
    void cleanUp() {
        tx.executeWithoutResult(s -> {
            for (String table : List.of("tb_malware_scan", "tb_resource", "tb_user_role", "tb_user")) {
                jdbc.update("DELETE FROM " + table + " WHERE user_seq = ?", user);
            }
            for (String table : List.of("tb_thumbnail", "tb_storage_deletion", "tb_outbox_event")) {
                jdbc.update("DELETE FROM " + table);
            }
        });
        storageKeys.forEach(key -> {
            storageService.delete(key);
            storageService.delete(ThumbnailStorage.keyOf(key));
        });
    }

    @Test
    void 업로드하면_만들어지고_원본을_지우면_함께_사라진다() throws Exception {
        File file = file("photo.png", png());
        tx.executeWithoutResult(s -> outboxAppender.append(OutboxEvent.contentChanged(user, file.seq())));

        awaitStatus(file, ThumbnailStatus.READY);
        var thumbnail = find(file);
        assertThat(ImageIO.read(new ByteArrayInputStream(thumbnail.image())).getWidth())
                .isEqualTo(512);
        assertThat(thumbnail.etag()).doesNotContain(file.key());

        remove(file);
        processDeletions();
        assertThat(status(file)).isEmpty();
        assertThat(thumbnailObjectExists(file)).isFalse();
    }

    @Test
    void 도입_전_파일은_처음_볼_때_한_번만_요청해_만든다() throws Exception {
        File file = file("old.png", png());

        assertThat(find(file).status()).isEqualTo(ThumbnailStatus.PENDING);
        find(file);

        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM tb_outbox_event WHERE event_type = 'THUMBNAIL_REQUESTED' AND aggregate_seq = ?",
                        Long.class,
                        file.seq()))
                .isEqualTo(1);
        awaitStatus(file, ThumbnailStatus.READY);
    }

    @Test
    void 요청한_지_오래됐는데_끝나지_않았으면_다시_요청한다() throws Exception {
        File file = file("stale.png", png());
        Instant now = Instant.now();

        assertThat(markRequested(file, now)).isTrue();
        assertThat(markRequested(file, now.plusSeconds(599))).isFalse();
        assertThat(markRequested(file, now.plusSeconds(601))).isTrue();
    }

    @Test
    void 손상된_파일은_다시_시도하지_않고_그림이_아닌_파일은_묻지도_않는다() throws Exception {
        File broken = file("broken.png", "broken".getBytes());
        File text = file("memo.txt", "memo".getBytes());

        generator.generate(user, broken.seq());

        assertThat(find(broken).status()).isEqualTo(ThumbnailStatus.UNAVAILABLE);
        assertThat(find(text).status()).isEqualTo(ThumbnailStatus.UNAVAILABLE);
        assertThat(status(text)).isEmpty();
    }

    @Test
    void 만드는_중에_원본이_지워지면_썸네일을_남기지_않는다() throws Exception {
        File file = file("deleted.png", png());
        doAnswer(call -> {
                    Object content = call.callRealMethod();
                    remove(file);
                    processDeletions();
                    return content;
                })
                .when(storageService)
                .getFileData(file.key());

        generator.generate(user, file.seq());

        assertThat(thumbnailObjectExists(file)).isFalse();
        assertThat(status(file)).isEmpty();
    }

    @Test
    void 올리다_죽어도_원본을_지우면_썸네일도_지워진다() throws Exception {
        File file = file("half.png", png());
        claim(file); // 상태 행만 있고 끝나지 않은 채 객체가 올라가 있다
        storageService.putObject(
                ThumbnailStorage.keyOf(file.key()), "image/jpeg", new ByteArrayInputStream(new byte[] {1}), 1);

        remove(file);
        processDeletions();

        assertThat(thumbnailObjectExists(file)).isFalse();
    }

    @Test
    void 앞선_시도가_올린_썸네일도_원본이_없어졌으면_지운다() throws Exception {
        File file = file("replaced.png", png());
        storageService.putObject(
                ThumbnailStorage.keyOf(file.key()), "image/jpeg", new ByteArrayInputStream(new byte[] {1}), 1);
        doAnswer(call -> {
                    Object content = call.callRealMethod();
                    // 덮어쓰기 — 원본 삭제는 유예되고 참조만 먼저 사라진다
                    tx.executeWithoutResult(s -> jdbc.update(
                            "DELETE FROM tb_resource WHERE user_seq = ? AND resource_seq = ?", user, file.seq()));
                    return content;
                })
                .when(storageService)
                .getFileData(file.key());

        generator.generate(user, file.seq());
        processDeletions();

        assertThat(thumbnailObjectExists(file)).isFalse();
        assertThat(status(file)).isEmpty();
    }

    @Test
    void 프로세스를_매번_죽이는_파일은_세_번에서_포기한다() throws Exception {
        File file = file("killer.png", png());
        doThrow(new RenderProcessException(134)).when(renderer).render(any(), eq("png"));
        try {
            for (int i = 0; i < 3; i++) {
                assertThatThrownBy(() -> generator.generate(user, file.seq()))
                        .isInstanceOf(RenderProcessException.class);
            }
            generator.generate(user, file.seq());
        } finally {
            reset(renderer);
        }

        assertThat(status(file)).contains(ThumbnailStatus.UNAVAILABLE);
        assertThat(markRequested(file, Instant.now())).isFalse();

        // 서버 탓이었을 수 있어 하루가 지나 다시 보면 처음부터 새로 시도한다
        Instant nextDay = Instant.now().plus(Duration.ofDays(1));
        assertThat(repository.findStatus(file.key(), nextDay.minus(Duration.ofDays(1))))
                .isEmpty();
        assertThat(markRequested(file, nextDay)).isTrue();
        generator.generate(user, file.seq());
        assertThat(status(file)).contains(ThumbnailStatus.READY);
    }

    @Test
    void 만들던_워커가_죽었으면_다시_볼_때_바로_요청한다() throws Exception {
        File file = file("abandoned.png", png());
        crash(file);

        assertThat(markRequested(file, Instant.now())).isTrue();
        assertThat(markRequested(file, Instant.now())).isFalse();
    }

    @Test
    void 스토리지_장애는_몇_번이든_다시_시도해_만든다() throws Exception {
        File file = file("retry.png", png());
        doThrow(new IllegalStateException("storage down"))
                .doThrow(new IllegalStateException("storage down"))
                .doThrow(new IllegalStateException("storage down"))
                .doThrow(new IllegalStateException("storage down"))
                .doCallRealMethod()
                .when(storageService)
                .getFileData(file.key());

        for (int i = 0; i < 4; i++) {
            assertThatThrownBy(() -> generator.generate(user, file.seq())).hasMessage("storage down");
        }
        generator.generate(user, file.seq());

        assertThat(status(file)).contains(ThumbnailStatus.READY);
    }

    @Test
    void 만들다_죽기를_세_번_되풀이하면_포기하고_그_전에는_만든다() throws Exception {
        File twice = file("twice.png", png());
        File thrice = file("thrice.png", png());
        for (int i = 0; i < 3; i++) {
            crash(thrice);
        }
        crash(twice);
        crash(twice);

        generator.generate(user, twice.seq());
        generator.generate(user, thrice.seq());

        assertThat(status(twice)).contains(ThumbnailStatus.READY);
        assertThat(status(thrice)).contains(ThumbnailStatus.UNAVAILABLE);
    }

    @Test
    void 다른_워커가_만드는_중이면_건너뛰고_끝난_결과를_덮지_않는다() throws Exception {
        File file = file("claimed.png", png());
        assertThat(claim(file)).isTrue();

        generator.generate(user, file.seq());
        assertThat(status(file)).contains(ThumbnailStatus.PENDING);

        tx.executeWithoutResult(s -> repository.complete(file.key(), ThumbnailStatus.READY, null, Instant.now()));
        assertThat(claim(file)).isFalse();
        assertThat(tx.<Boolean>execute(s -> repository.lockPending(file.key()))).isFalse();
    }

    @Test
    void 너무_큰_원본은_내려받지_않는다() throws Exception {
        File file = file("huge.png", png());
        tx.executeWithoutResult(s -> jdbc.update(
                "UPDATE tb_resource SET size_byte = ? WHERE user_seq = ? AND resource_seq = ?",
                51L * 1024 * 1024,
                user,
                file.seq()));

        generator.generate(user, file.seq());

        assertThat(status(file)).contains(ThumbnailStatus.UNAVAILABLE);
        verify(storageService, never()).getFileData(file.key());
    }

    @Test
    void 감염된_파일의_썸네일은_만들어졌어도_주지_않는다() throws Exception {
        File file = file("infected.png", png());
        generator.generate(user, file.seq());
        markInfected(file);

        assertThat(status(file)).contains(ThumbnailStatus.READY);
        assertThat(find(file).status()).isEqualTo(ThumbnailStatus.UNAVAILABLE);
    }

    @Test
    void 이미_감염으로_판정된_파일은_만들지_않는다() throws Exception {
        File file = file("infected-first.png", png());
        markInfected(file);

        generator.generate(user, file.seq());

        assertThat(status(file)).contains(ThumbnailStatus.UNAVAILABLE);
        assertThat(thumbnailObjectExists(file)).isFalse();
    }

    private boolean claim(File file) {
        Instant now = Instant.now();
        return tx.execute(
                s -> repository.claim(file.key(), now, now.plusSeconds(60)).isPresent());
    }

    /** 점유한 채 죽고 점유 시간이 지난 상태 */
    private void crash(File file) {
        Instant past = Instant.now().minusSeconds(60);
        tx.executeWithoutResult(s -> repository.claim(file.key(), past, past.plusSeconds(1)));
        tx.executeWithoutResult(s -> jdbc.update(
                "UPDATE tb_thumbnail SET claimed_until = now() - interval '1 hour' WHERE storage_key = ?", file.key()));
    }

    private void markInfected(File file) {
        tx.executeWithoutResult(s -> malwareScanRepository.save(new MalwareScan(
                file.key(), user, file.seq(), MalwareScanStatus.INFECTED, "test", null, null, null, 0, Instant.now())));
    }

    private Optional<ThumbnailStatus> status(File file) {
        return repository.findStatus(file.key(), Instant.now().minus(Duration.ofDays(1)));
    }

    private boolean markRequested(File file, Instant now) {
        return tx.execute(
                s -> repository.markRequested(file.key(), now.minusSeconds(600), now.minus(Duration.ofDays(1)), now));
    }

    private Thumbnail find(File file) {
        return useCase.find(new FileDownloadCommand(file.seq(), null), user);
    }

    private void awaitStatus(File file, ThumbnailStatus status) {
        await().atMost(WAIT).untilAsserted(() -> assertThat(status(file)).contains(status));
    }

    private boolean thumbnailObjectExists(File file) {
        return storageService
                .findLastModified(ThumbnailStorage.keyOf(file.key()))
                .isPresent();
    }

    private void remove(File file) {
        tx.executeWithoutResult(s -> {
            jdbc.update("DELETE FROM tb_resource WHERE user_seq = ? AND resource_seq = ?", user, file.seq());
            storageDeletionService.register(List.of(file.key()));
        });
    }

    /** 원본을 지우면서 넣은 썸네일 행까지 */
    private void processDeletions() {
        await().atMost(WAIT).untilAsserted(() -> {
            storageDeletionProcessor.processDue();
            assertThat(jdbc.queryForObject("SELECT count(*) FROM tb_storage_deletion", Long.class))
                    .isZero();
        });
    }

    private File file(String name, byte[] content) {
        String key = user + "/" + UUID.randomUUID();
        storageKeys.add(key);
        storageService.putObject(key, "application/octet-stream", new ByteArrayInputStream(content), content.length);
        long seq = tx.execute(s -> {
            long created = StowbaseFixtures.of(jdbc).file(user, null, name);
            jdbc.update(
                    "UPDATE tb_resource SET resource_save_name = ?, ext = ?, size_byte = ? WHERE user_seq = ? AND resource_seq = ?",
                    key,
                    name.substring(name.lastIndexOf('.') + 1),
                    content.length,
                    user,
                    created);
            return created;
        });
        return new File(seq, key);
    }

    private static byte[] png() throws Exception {
        var out = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(1_024, 768, BufferedImage.TYPE_INT_RGB), "png", out);
        return out.toByteArray();
    }

    private record File(long seq, String key) {}
}
