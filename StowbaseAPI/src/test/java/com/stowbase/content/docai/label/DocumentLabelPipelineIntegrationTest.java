package com.stowbase.content.docai.label;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.stowbase.common.StowbaseFixtures;
import com.stowbase.common.StowbaseIntegrationTest;
import com.stowbase.common.file.model.FileData;
import com.stowbase.common.outbox.model.OutboxEvent;
import com.stowbase.common.outbox.service.OutboxAppender;
import com.stowbase.content.docai.llm.LlmOutputTruncatedException;
import com.stowbase.drive.resource.insight.DocumentLabels;
import com.stowbase.drive.resource.insight.DocumentTag;
import com.stowbase.drive.resource.insight.DocumentType;
import com.stowbase.drive.storage.service.StorageService;
import com.stowbase.identity.user.enums.RoleType;
import com.stowbase.platform.systemconfig.service.SystemConfigService;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.kafka.KafkaContainer;

/**
 * 분류 E2E — outbox → Kafka → 추출 → 분류. LLM 자리에는 가짜 분류기를 둔다.
 * OpenSearch 는 일부러 띄우지 않는다 — 색인이 죽어도 분류는 따로 돈다. 워커가 다른 트랜잭션에서 돌므로 커밋하고 직접 지운다.
 */
@StowbaseIntegrationTest
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class DocumentLabelPipelineIntegrationTest {

    private static final Duration WAIT = Duration.ofSeconds(60);
    private static final DocumentLabels CONTRACT =
            new DocumentLabels(DocumentType.CONTRACT, List.of(DocumentTag.LEGAL));
    private static final DocumentLabels REPORT = new DocumentLabels(DocumentType.REPORT, List.of());

    static final KafkaContainer KAFKA =
            new KafkaContainer(System.getProperty("stowbase.test.kafka.image", "apache/kafka:4.1.1"));

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        KAFKA.start();
        registry.add("spring.kafka.bootstrap-servers", KAFKA::getBootstrapServers);
        registry.add("spring.kafka.admin.auto-create", () -> "true");
        registry.add("stowbase.document.worker.enabled", () -> "true");
        registry.add("stowbase.document.embedding.provider", () -> "hash");
        registry.add("stowbase.document.index.url", () -> "http://localhost:1");
        registry.add("stowbase.document.topic.partitions", () -> "1");
        registry.add("stowbase.document.topic.retry-attempts", () -> "2");
        registry.add("stowbase.document.topic.retry-initial-interval", () -> "100ms");
        registry.add("stowbase.outbox.relay-interval", () -> "200ms");
    }

    @MockitoBean
    DocumentClassifier classifier;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    TransactionTemplate tx;

    @Autowired
    OutboxAppender outboxAppender;

    @Autowired
    StorageService storageService;

    @Autowired
    SystemConfigService systemConfigService;

    private final List<String> storageKeys = new ArrayList<>();
    private int user;
    private int receiver;

    @BeforeAll
    void setUp() {
        user = tx.execute(s -> StowbaseFixtures.of(jdbc).user(StowbaseFixtures.DEFAULT_TENANT, RoleType.USER, "label"));
        receiver = tx.execute(
                s -> StowbaseFixtures.of(jdbc).user(StowbaseFixtures.DEFAULT_TENANT, RoleType.USER, "label-to"));
        tx.executeWithoutResult(s -> systemConfigService.upsertDocumentAiStatus(
                StowbaseFixtures.DEFAULT_TENANT, true, StowbaseFixtures.ADMIN));
    }

    @BeforeEach
    void classify() {
        reset(classifier);
        doReturn("v1").when(classifier).version();
        doReturn(DocumentLabels.EMPTY).when(classifier).classify(anyString(), anyString());
        doReturn(CONTRACT).when(classifier).classify(anyString(), contains("계약"));
        doReturn(REPORT).when(classifier).classify(anyString(), contains("보고"));
    }

    @AfterAll
    void cleanUp() {
        tx.executeWithoutResult(s -> {
            for (String table : List.of(
                    "tb_malware_scan",
                    "tb_document_chunk",
                    "tb_document_index",
                    "tb_resource",
                    "tb_user_role",
                    "tb_user")) {
                jdbc.update("DELETE FROM " + table + " WHERE user_seq IN (?, ?)", user, receiver);
            }
            jdbc.update("DELETE FROM tb_outbox_event");
            jdbc.update(
                    "DELETE FROM tb_system_config WHERE tenant_seq = ? AND setting_key = 'document_ai_status'",
                    StowbaseFixtures.DEFAULT_TENANT);
        });
        storageKeys.forEach(storageService::delete);
    }

    @Test
    void 추출이_끝나면_분류하고_새_내용이면_다시_분류한다() {
        long file = file("a.txt");
        attach(file, "용역 계약 내용");
        emit(file);
        awaitLabels(file, "CONTRACT|{LEGAL}|v1");

        // 같은 내용의 이벤트(백필)로는 LLM 을 다시 부르지 않는다
        emit(file);
        await().pollDelay(Duration.ofSeconds(3)).until(() -> true);
        verify(classifier, times(1)).classify(anyString(), anyString());

        attach(file, "분기 보고 내용");
        emit(file);
        awaitLabels(file, "REPORT|{}|v1");

        // 본문이 없는 내용으로 바뀌면 분류도 지워진다
        attach(file, "   ");
        emit(file);
        awaitLabels(file, "-|-|-");
    }

    @Test
    void 일시_장애는_재시도로_회복한다() {
        doThrow(new IllegalStateException("429 rate limit"))
                .doReturn(CONTRACT)
                .when(classifier)
                .classify(anyString(), contains("재시도"));
        long file = file("retry.txt");
        attach(file, "재시도 문서");

        emit(file);

        awaitLabels(file, "CONTRACT|{LEGAL}|v1");
        verify(classifier, times(2)).classify(anyString(), contains("재시도"));
    }

    @Test
    void 재시도를_다_써도_추출은_남고_다음_파일을_막지_않으며_백필로_다시_분류한다() {
        doThrow(new IllegalStateException("LLM down")).when(classifier).classify(anyString(), contains("장애"));
        long file = file("down.txt");
        attach(file, "장애 문서");
        long next = file("next.txt");
        attach(next, "다음 계약");

        emit(file);
        await().atMost(WAIT).untilAsserted(() -> verify(classifier, atLeast(3)).classify(anyString(), contains("장애")));
        emit(next);
        awaitLabels(next, "CONTRACT|{LEGAL}|v1");
        awaitLabels(file, "-|-|-");
        assertThat(jdbc.queryForObject(
                        "SELECT status FROM tb_document_index WHERE user_seq = ? AND resource_seq = ?",
                        String.class,
                        user,
                        file))
                .isEqualTo("EXTRACTED");

        doReturn(REPORT).when(classifier).classify(anyString(), contains("장애"));
        emit(file);
        awaitLabels(file, "REPORT|{}|v1");
    }

    @Test
    void 출력_상한에_걸린_응답은_다시_부르지_않고_다음_파일로_간다() {
        doThrow(new LlmOutputTruncatedException("limit")).when(classifier).classify(anyString(), contains("추론"));
        long file = file("reasoning.txt");
        attach(file, "추론 문서");
        long next = file("after.txt");
        attach(next, "뒤 계약");

        emit(file);
        await().atMost(WAIT).untilAsserted(() -> verify(classifier).classify(anyString(), contains("추론")));
        emit(next);

        awaitLabels(next, "CONTRACT|{LEGAL}|v1"); // 분류 토픽은 파티션 하나 — 다시 불렀다면 그 뒤에야 온다
        verify(classifier, times(1)).classify(anyString(), contains("추론"));
    }

    @Test
    void 색인은_끝나고_분류만_밀린_파일은_소유자가_바뀌면_새_소유자로_분류한다() {
        doThrow(new LlmOutputTruncatedException("limit")).when(classifier).classify(anyString(), contains("이관"));
        long file = file("moved.txt");
        attach(file, "이관 문서");
        emit(file);
        await().atMost(WAIT).untilAsserted(() -> verify(classifier).classify(anyString(), contains("이관")));

        doReturn(REPORT).when(classifier).classify(anyString(), contains("이관"));
        tx.executeWithoutResult(s -> {
            jdbc.update(
                    "UPDATE tb_document_index SET status = 'INDEXED', embedding_model = 'done' WHERE user_seq = ? AND resource_seq = ?",
                    user,
                    file);
            jdbc.update(
                    "UPDATE tb_resource SET user_seq = ?, owner_seq = ?, latest_owner_seq = ? WHERE user_seq = ? AND resource_seq = ?",
                    receiver,
                    receiver,
                    receiver,
                    user,
                    file);
            outboxAppender.append(OutboxEvent.moved(receiver, file, user));
        });

        awaitLabels(receiver, file, "REPORT|{}|v1");
    }

    @Test
    void 감염된_파일의_본문은_분류기로_가지_않는다() {
        long infected = file("infected.txt");
        String key = attach(infected, "감염 문서");
        tx.executeWithoutResult(s -> jdbc.update(
                "INSERT INTO tb_malware_scan (storage_key, user_seq, resource_seq, status, scanned_date) VALUES (?, ?, ?, 'INFECTED', CURRENT_TIMESTAMP)",
                key,
                user,
                infected));
        long next = file("clean.txt");
        attach(next, "깨끗한 계약");

        emit(infected);
        await().atMost(WAIT)
                .untilAsserted(() -> assertThat(jdbc.queryForList(
                                "SELECT status FROM tb_document_index WHERE user_seq = ? AND resource_seq = ?",
                                String.class,
                                user,
                                infected))
                        .containsExactly("FAILED")); // 내용 토픽은 파티션이 여럿이라 뒤 파일이 앞지를 수 있다
        emit(next);

        awaitLabels(next, "CONTRACT|{LEGAL}|v1");
        verify(classifier, never()).classify(any(), contains("감염"));
    }

    // ---------------------------------------------------------------- helpers

    private long file(String name) {
        return tx.execute(s -> StowbaseFixtures.of(jdbc).file(user, null, name));
    }

    /** 내용 객체를 올리고 resource_save_name 을 그 키로 — 업로드 완료와 같은 상태 */
    private String attach(long resourceSeq, String text) {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        String key = "label-it/" + UUID.randomUUID();
        storageService.upload(new FileData("text/plain", new ByteArrayInputStream(bytes), bytes.length), key);
        storageKeys.add(key);
        tx.executeWithoutResult(s -> jdbc.update(
                "UPDATE tb_resource SET resource_save_name = ? WHERE user_seq = ? AND resource_seq = ?",
                key,
                user,
                resourceSeq));
        return key;
    }

    private void emit(long resourceSeq) {
        tx.executeWithoutResult(s -> outboxAppender.append(OutboxEvent.contentChanged(user, resourceSeq)));
    }

    private void awaitLabels(long resourceSeq, String expected) {
        awaitLabels(user, resourceSeq, expected);
    }

    /** 지금 추출한 내용의 분류. 없으면 -|-|- */
    private void awaitLabels(int owner, long resourceSeq, String expected) {
        await().atMost(WAIT)
                .untilAsserted(() -> assertThat(jdbc.queryForList(
                                "SELECT concat_ws('|', coalesce(document_type, '-'), coalesce(tags::text, '-'), coalesce(label_version, '-')) "
                                        + "FROM tb_document_index WHERE user_seq = ? AND resource_seq = ? AND label_content_key = content_key "
                                        + "UNION ALL SELECT '-|-|-' FROM tb_document_index WHERE user_seq = ? AND resource_seq = ? AND label_content_key IS DISTINCT FROM content_key",
                                String.class,
                                owner,
                                resourceSeq,
                                owner,
                                resourceSeq))
                        .containsExactly(expected));
    }
}
