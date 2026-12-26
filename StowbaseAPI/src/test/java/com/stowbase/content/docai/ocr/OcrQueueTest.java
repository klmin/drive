package com.stowbase.content.docai.ocr;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.stowbase.common.StowbaseFixtures;
import com.stowbase.common.StowbaseIntegrationTest;
import com.stowbase.common.file.model.FileData;
import com.stowbase.common.outbox.service.OutboxAppender;
import com.stowbase.content.docai.config.DocumentAiProperty;
import com.stowbase.content.docai.extract.Chunker;
import com.stowbase.content.docai.extract.DocumentExtractionService;
import com.stowbase.content.docai.extract.DocumentExtractionService.Outcome;
import com.stowbase.content.docai.extract.ExtractedText;
import com.stowbase.content.docai.extract.TextExtractor;
import com.stowbase.content.docai.metrics.DocumentAiMetrics;
import com.stowbase.content.docai.model.DocumentIndexState;
import com.stowbase.content.docai.model.DocumentIndexStatus;
import com.stowbase.content.docai.repository.DocumentRepository;
import com.stowbase.content.docai.source.DocumentSourceReader;
import com.stowbase.content.docai.tenant.DocumentAiTenantPolicy;
import com.stowbase.drive.storage.service.StorageService;
import com.stowbase.identity.user.enums.RoleType;
import java.io.ByteArrayInputStream;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.stream.LongStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

/** 두 워커가 동시에 집는 것까지 보려고 커밋하고 직접 지운다 */
@StowbaseIntegrationTest
class OcrQueueTest {

    private static final Instant NOW = Instant.parse("2026-12-23T00:00:00Z");
    private static final Duration LEASE = Duration.ofMinutes(10);

    @Autowired
    OcrQueue queue;

    @Autowired
    DocumentRepository documentRepository;

    @Autowired
    DocumentSourceReader sourceReader;

    @Autowired
    OutboxAppender outboxAppender;

    @Autowired
    DocumentAiProperty property;

    @Autowired
    DocumentAiMetrics metrics;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    TransactionTemplate tx;

    private final List<Integer> users = new ArrayList<>();
    private int otherTenant;
    private int heavy;
    private int light;

    @BeforeEach
    void setUp() {
        jdbc.update("DELETE FROM tb_ocr_turn");
        otherTenant = jdbc.queryForObject("""
                INSERT INTO tb_tenant (tenant_name, tenant_type, user_mode, status, login_type, register_user_seq)
                VALUES ('OCR 다른 테넌트', 'SYSTEM_MANAGED', 'MULTI', 'ACTIVE', 'LOCAL', 1) RETURNING tenant_seq
                """, Integer.class);
        heavy = user(StowbaseFixtures.DEFAULT_TENANT);
        light = user(StowbaseFixtures.DEFAULT_TENANT);
    }

    @AfterEach
    void cleanUp() {
        tx.executeWithoutResult(s -> {
            for (int user : users) {
                documentRepository.deleteAllOfUser(user);
                jdbc.update("DELETE FROM tb_resource WHERE user_seq = ?", user);
                jdbc.update("DELETE FROM tb_user_role WHERE user_seq = ?", user);
                jdbc.update("DELETE FROM tb_user WHERE user_seq = ?", user);
            }
            jdbc.update("DELETE FROM tb_outbox_event");
            jdbc.update("DELETE FROM tb_ocr_turn");
            jdbc.update("DELETE FROM tb_tenant WHERE tenant_seq = ?", otherTenant);
        });
    }

    @Test
    void 한_사용자가_300건을_쌓아도_다른_사용자의_파일이_바로_다음_차례다() {
        LongStream.rangeClosed(1, 300).forEach(seq -> pending(heavy, seq, NOW.plusSeconds(seq)));
        assertThat(claim(NOW.plusSeconds(400)))
                .extracting(OcrClaim::userSeq, OcrClaim::resourceSeq)
                .containsExactly(heavy, 1L);

        pending(light, 1, NOW.plusSeconds(500)); // 가장 늦게 왔다

        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            order.add(claim(NOW.plusSeconds(501 + i)).userSeq());
        }
        assertThat(order).containsExactly(light, heavy, heavy);

        pending(light, 2, NOW.plusSeconds(600)); // 전에 차례를 쓴 사용자도 마찬가지다
        assertThat(claim(NOW.plusSeconds(601)).userSeq()).isEqualTo(light);
    }

    @Test
    void 계정이_많은_테넌트도_다른_테넌트의_다음_차례를_미루지_못한다() {
        for (int i = 0; i < 100; i++) {
            pending(user(StowbaseFixtures.DEFAULT_TENANT), 1, NOW.plusSeconds(i));
        }
        assertThat(claim(NOW.plusSeconds(200))).isNotNull(); // 이 테넌트가 차례를 썼다

        int other = user(otherTenant);
        for (int round = 0; round < 3; round++) {
            Instant at = NOW.plusSeconds(300 + round * 10);
            pending(other, round, at);
            pending(user(StowbaseFixtures.DEFAULT_TENANT), 1, NOW); // 차례를 쓴 적 없는 새 계정이고 더 먼저 요청했다

            assertThat(claim(at.plusSeconds(1)).userSeq()).isEqualTo(other);
            assertThat(claim(at.plusSeconds(2)).userSeq()).isNotEqualTo(other);
        }
    }

    @Test
    void 테넌트가_없는_사용자들도_한_테넌트처럼_차례를_받는다() {
        int first = user(null);
        int second = user(null);
        pending(first, 1, NOW);
        pending(second, 1, NOW.plusSeconds(1));
        pending(heavy, 1, NOW.plusSeconds(2));

        assertThat(claim(NOW.plusSeconds(3)).userSeq()).isEqualTo(first);
        assertThat(claim(NOW.plusSeconds(4)).userSeq()).isEqualTo(heavy);
        assertThat(claim(NOW.plusSeconds(5)).userSeq()).isEqualTo(second);
    }

    @Test
    void 읽는_동안_소유자가_바뀌면_옛_점유는_새_행을_건드리지_못하고_점유가_끝나면_다시_집는다() {
        pending(heavy, 1, NOW);
        OcrClaim old = claim(NOW);
        tx.executeWithoutResult(s -> documentRepository.changeOwner(heavy, light, List.of(1L)));

        tx.executeWithoutResult(s -> queue.release(old, NOW));
        tx.executeWithoutResult(s -> queue.drop(old));

        assertThat(claim(NOW.plus(LEASE))).isNull();
        assertThat(claim(NOW.plus(LEASE).plusSeconds(1)))
                .extracting(OcrClaim::userSeq, OcrClaim::resourceSeq, OcrClaim::attempt)
                .containsExactly(light, 1L, 2);
    }

    @Test
    void 점유가_끝나_두_워커가_같은_파일을_읽으면_먼저_끝난_결과만_남는다() throws Exception {
        long file = tx.execute(s -> StowbaseFixtures.of(jdbc).file(heavy, null, "scan.png"));
        jdbc.update(
                "UPDATE tb_resource SET resource_save_name = 'key' WHERE user_seq = ? AND resource_seq = ?",
                heavy,
                file);
        pending(heavy, file, NOW);
        OcrClaim slow = claim(NOW);
        OcrClaim fast = claim(NOW.plus(LEASE).plusSeconds(1));

        var ocr = mock(OcrTextExtractor.class);
        when(ocr.supports("png")).thenReturn(true);
        var service = extractionService(ocr);
        // 느린 워커가 읽는 동안 빠른 워커가 끝낸다
        when(ocr.extract(any(), eq("png"), any()))
                .thenAnswer(i -> {
                    assertThat(service.recognize(fast)).isEqualTo(Outcome.EXTRACTED);
                    return ExtractedText.plain("늦은 결과", false);
                })
                .thenReturn(ExtractedText.plain("먼저 끝난 결과", false));

        assertThat(service.recognize(slow)).isEqualTo(Outcome.SKIPPED);
        tx.executeWithoutResult(s -> queue.drop(slow)); // 워커가 SKIPPED 뒤에 하는 일

        assertThat(jdbc.queryForList(
                        "SELECT content FROM tb_document_chunk WHERE user_seq = ? AND resource_seq = ?",
                        String.class,
                        heavy,
                        file))
                .containsExactly("먼저 끝난 결과");
        assertThat(row(file)).containsEntry("status", "EXTRACTED").containsEntry("attempt", 2);
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM tb_outbox_event WHERE aggregate_seq = ?", Integer.class, file))
                .isEqualTo(1);
    }

    private DocumentExtractionService extractionService(OcrTextExtractor ocr) {
        var tenantPolicy = mock(DocumentAiTenantPolicy.class);
        when(tenantPolicy.needsText(any())).thenReturn(true);
        var storage = mock(StorageService.class);
        when(storage.getFileData("key"))
                .thenAnswer(i -> new FileData("image/png", new ByteArrayInputStream(new byte[] {1}), 1L));
        return new DocumentExtractionService(
                sourceReader,
                documentRepository,
                tenantPolicy,
                storage,
                mock(TextExtractor.class),
                ocr,
                Chunker.of(property.chunk()),
                outboxAppender,
                tx,
                property.extract(),
                metrics);
    }

    /** @param tenantSeq null 이면 테넌트가 없는 사용자 */
    private int user(Integer tenantSeq) {
        int user = tx.execute(s -> StowbaseFixtures.of(jdbc)
                .user(tenantSeq == null ? StowbaseFixtures.DEFAULT_TENANT : tenantSeq, RoleType.USER, "ocr-user"));
        if (tenantSeq == null) {
            jdbc.update("UPDATE tb_user SET tenant_seq = NULL WHERE user_seq = ?", user);
        }
        users.add(user);
        return user;
    }

    @Test
    void 점유한_파일은_점유가_끝나야_다시_집고_시도_수가_늘어난다() {
        pending(heavy, 1, NOW);

        assertThat(claim(NOW).attempt()).isEqualTo(1);
        assertThat(claim(NOW.plus(LEASE))).isNull();
        assertThat(claim(NOW.plus(LEASE).plusSeconds(1)).attempt()).isEqualTo(2); // 읽던 WAS 가 죽었다
    }

    @Test
    void 놓은_파일은_시도로_세지_않고_정한_시각_뒤에_다시_집는다() {
        pending(heavy, 1, NOW);
        OcrClaim claim = claim(NOW);
        tx.executeWithoutResult(s -> queue.release(claim, NOW.plusSeconds(60)));

        assertThat(claim(NOW.plusSeconds(60))).isNull();
        assertThat(claim(NOW.plusSeconds(61)).attempt()).isEqualTo(1);
    }

    @Test
    void 점유를_잃은_워커는_다른_워커의_점유나_새_내용을_건드리지_못한다() {
        pending(heavy, 1, NOW);
        OcrClaim lost = claim(NOW);
        claim(NOW.plus(LEASE).plusSeconds(1));

        tx.executeWithoutResult(s -> queue.release(lost, NOW));
        tx.executeWithoutResult(s -> queue.drop(lost));

        assertThat(row(1)).containsEntry("attempt", 2).containsEntry("status", "PENDING");
    }

    @Test
    void 일부_쪽을_기다리는_파일은_색인된_뒤에도_집고_끝내면_대기열에서_빠진다() {
        pending(heavy, 1, NOW);
        pending(heavy, 2, NOW);
        jdbc.update(
                "UPDATE tb_document_index SET status = CASE resource_seq WHEN 1 THEN 'INDEXED' ELSE 'PENDING' END, ocr_pages = '{3,5}' WHERE user_seq = ?",
                heavy);
        assertThat(documentRepository.findIndex(heavy, 1).orElseThrow().ocrPages())
                .containsExactly(3, 5);

        assertThat(claim(NOW).resourceSeq()).isEqualTo(1);
        tx.executeWithoutResult(s -> documentRepository.settlePartial(heavy, 1, false));
        assertThat(claim(NOW).resourceSeq()).isEqualTo(2);
        tx.executeWithoutResult(s -> documentRepository.settlePartial(heavy, 2, true));

        assertThat(claim(NOW.plus(LEASE).plusSeconds(1))).isNull();
        assertThat(row(1)).containsEntry("status", "INDEXED"); // 다시 색인할 것이 없다
        assertThat(row(2)).containsEntry("status", "EXTRACTED");
    }

    @Test
    void AI_를_끄면_쓰던_본문은_두고_대기만_풀어_백필이_다시_추출하게_한다() {
        pending(heavy, 1, NOW);
        OcrClaim unread = claim(NOW);
        pending(heavy, 2, NOW);
        jdbc.update(
                "UPDATE tb_document_index SET status = 'INDEXED', ocr_pages = '{3}', text_format = ? WHERE user_seq = ? AND resource_seq = 2",
                DocumentIndexState.TEXT_FORMAT - 1, heavy);
        OcrClaim indexed = claim(NOW);

        assertThat(tx.<Boolean>execute(s -> queue.stopWaiting(unread))).isFalse();
        assertThat(tx.<Boolean>execute(s -> queue.stopWaiting(indexed))).isTrue();
        assertThat(documentRepository.findIndex(heavy, 2).orElseThrow().outdatedText("pdf"))
                .isTrue();
    }

    @Test
    void 읽을_쪽을_적어_넣고_다_읽으면_비운다() {
        long file = tx.execute(s -> StowbaseFixtures.of(jdbc).file(heavy, null, "scan.pdf"));
        jdbc.update(
                "UPDATE tb_resource SET resource_save_name = 'key' WHERE user_seq = ? AND resource_seq = ?",
                heavy,
                file);
        var source = sourceReader.find(heavy, file).orElseThrow();

        tx.executeWithoutResult(s -> documentRepository.requestOcr(source, List.of(3, 31)));
        var waiting = documentRepository.findIndex(heavy, file).orElseThrow();
        assertThat(waiting.status()).isEqualTo(DocumentIndexStatus.PENDING);
        assertThat(waiting.ocrPages()).containsExactly(3, 31);

        tx.executeWithoutResult(
                s -> documentRepository.saveExtracted(source, List.of(), ExtractedText.plain("계약", true), 1));
        var read = documentRepository.findIndex(heavy, file).orElseThrow();
        assertThat(read.ocrPages()).isEmpty();
        assertThat(read.truncated()).isTrue();
    }

    @Test
    void 뺀_파일은_처리한_적_없는_것이_된다() {
        pending(heavy, 1, NOW);
        OcrClaim claim = claim(NOW);
        jdbc.update(
                "INSERT INTO tb_document_chunk (user_seq, resource_seq, version_number, chunk_no, content, char_start, char_end, token_count) VALUES (?, 1, 1, 0, '- 1 -', 0, 5, 1)",
                heavy);
        tx.executeWithoutResult(s -> queue.drop(claim));

        assertThat(documentRepository.findIndex(heavy, 1)).isEmpty();
        assertThat(documentRepository.findRawChunks(heavy, 1, 1)).isEmpty();
    }

    @Test
    void 파일을_빼는_동안_온_복원_이벤트는_끝날_때까지_기다렸다가_처리한_적_없는_파일로_본다() throws Exception {
        pending(heavy, 1, NOW);
        OcrClaim claim = claim(NOW);
        try (var executor = Executors.newSingleThreadExecutor()) {
            var restored = tx.execute(s -> {
                queue.lock(claim);
                var restoring = executor.submit(() -> tx.execute(n -> documentRepository.lockIndex(heavy, 1)));
                assertThatThrownBy(() -> restoring.get(500, TimeUnit.MILLISECONDS))
                        .isInstanceOf(TimeoutException.class);
                queue.drop(claim);
                return restoring;
            });
            assertThat(restored.get(5, TimeUnit.SECONDS)).isEmpty(); // 비어 있으면 추출부터 다시 쌓는다
        }
    }

    @Test
    void 두_워커가_동시에_집어도_서로_다른_파일을_집는다() {
        pending(heavy, 1, NOW);
        int other = user(otherTenant);
        pending(other, 1, NOW);

        tx.executeWithoutResult(s -> {
            OcrClaim first = queue.claim(NOW, NOW.plus(LEASE)).orElseThrow();
            var separate = new TransactionTemplate(tx.getTransactionManager());
            separate.setPropagationBehavior(TransactionTemplate.PROPAGATION_REQUIRES_NEW);
            OcrClaim second =
                    separate.execute(n -> queue.claim(NOW, NOW.plus(LEASE)).orElseThrow());
            assertThat(second.userSeq()).isNotEqualTo(first.userSeq());
        });
    }

    private OcrClaim claim(Instant now) {
        return tx.execute(s -> queue.claim(now, now.plus(LEASE)).orElse(null));
    }

    private void pending(int userSeq, long resourceSeq, Instant requestedAt) {
        jdbc.update("""
                INSERT INTO tb_document_index (user_seq, resource_seq, version_number, content_key, status, update_date)
                VALUES (?, ?, 1, 'key', 'PENDING', ?)
                """, userSeq, resourceSeq, Timestamp.from(requestedAt));
    }

    private Map<String, Object> row(long resourceSeq) {
        return jdbc.queryForMap(
                "SELECT status, attempt FROM tb_document_index WHERE user_seq = ? AND resource_seq = ?",
                heavy,
                resourceSeq);
    }
}
