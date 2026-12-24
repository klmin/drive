package com.stowbase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import com.stowbase.common.outbox.model.OutboxEvent;
import com.stowbase.common.outbox.model.OutboxEventType;
import com.stowbase.common.outbox.model.OutboxMessage;
import com.stowbase.common.outbox.model.OutboxTopics;
import com.stowbase.common.outbox.properties.OutboxProperty;
import com.stowbase.common.outbox.publisher.KafkaOutboxPublisher;
import com.stowbase.content.docai.config.DocumentEventListener;
import com.stowbase.content.docai.extract.DocumentExtractionService;
import com.stowbase.content.docai.index.DocumentIndexingService;
import com.stowbase.content.docai.label.DocumentLabelListener;
import com.stowbase.content.docai.label.DocumentLabelService;
import com.stowbase.content.docai.metadata.DocumentMetadataService;
import com.stowbase.content.malware.config.MalwareEventListener;
import com.stowbase.content.malware.service.MalwareScanService;
import com.stowbase.content.pii.config.PiiEventListener;
import com.stowbase.content.pii.scan.PiiScanService;
import com.stowbase.content.thumbnail.config.ThumbnailEventListener;
import com.stowbase.content.thumbnail.service.ThumbnailGenerator;
import com.stowbase.drive.postprocess.orchestrator.PostProcessingOrchestrator;
import com.stowbase.drive.postprocess.orchestrator.dto.PostProcessQuotaChangeDto;
import com.stowbase.drive.quota.config.QuotaEventListener;
import com.stowbase.notification.config.NotificationEventListener;
import com.stowbase.notification.email.queue.MailWorker;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.jackson.autoconfigure.JacksonAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.core.KafkaTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * Kafka 이벤트 형식의 계약 — 보내는 쪽과 받는 쪽이 {@code src/test/resources/contracts/outbox} 의 같은 메시지를 지킨다.
 * <p>
 * 배포 중에는 옛 WAS 와 새 WAS 가 함께 돌고, 토픽·DLQ 에는 옛 형식의 메시지가 남아 있다. 계약 파일이 깨지면 그 메시지를 읽지 못한다는 뜻이다.
 * 형식을 바꾸면 있던 파일을 {@code old} 폴더로 옮기고 새 형식을 적는다. 옛 파일은 그 메시지가 토픽·DLQ 에서 사라질 때까지 지우지 않는다.
 */
@DisplayName("Kafka 이벤트 형식")
@SpringBootTest(classes = JacksonAutoConfiguration.class, webEnvironment = WebEnvironment.NONE)
class OutboxContractTest {

    private static final Path CONTRACTS = Path.of("src/test/resources/contracts/outbox");
    private static final Instant OCCURRED_AT = Instant.parse("2026-01-02T03:04:05.678901Z");
    private static final Instant SOURCE_AT = Instant.parse("2026-01-02T03:00:00.123456Z");

    /** 계약 파일마다 그 메시지를 만드는 이벤트 */
    private static final Map<String, OutboxEvent> EVENTS = Map.ofEntries(
            Map.entry("content-changed", OutboxEvent.contentChanged(7, 101)),
            Map.entry("renamed", OutboxEvent.renamed(7, 101)),
            Map.entry("moved", OutboxEvent.moved(7, 101, 8)),
            Map.entry("trashed", OutboxEvent.trashed(7, 101)),
            Map.entry("restored", OutboxEvent.restored(7, 101)),
            Map.entry("purged-resource", OutboxEvent.purged(7, 101, List.of(101L, 102L, 3_000_000_000L))),
            Map.entry("purged-user", OutboxEvent.userPurged(7)),
            Map.entry("extracted", OutboxEvent.extracted(7, 101, SOURCE_AT, true)),
            Map.entry("quota-used", OutboxEvent.quotaUsed(7, 8)),
            Map.entry("mail-requested", OutboxEvent.mailRequested(55)),
            Map.entry("thumbnail-requested", OutboxEvent.thumbnailRequested(7, 101)));

    /** 운영과 같은 설정(application.yml 의 spring.jackson)으로 만든 매퍼 */
    @Autowired
    private JsonMapper jsonMapper;

    private final DocumentExtractionService extractionService = mock();
    private final DocumentIndexingService indexingService = mock();
    private final DocumentMetadataService metadataService = mock();
    private final DocumentLabelService labelService = mock();
    private final MalwareScanService malwareScanService = mock();
    private final PiiScanService piiScanService = mock();
    private final ThumbnailGenerator thumbnailGenerator = mock();
    private final PostProcessingOrchestrator postProcessing = mock();
    private final MailWorker mailWorker = mock();

    static Stream<String> contracts() {
        return EVENTS.keySet().stream().sorted();
    }

    @ParameterizedTest
    @MethodSource("contracts")
    void 보내는_메시지는_계약의_토픽_키_본문과_같다(String name) {
        KafkaTemplate<String, String> kafkaTemplate = mock();
        when(kafkaTemplate.send(anyString(), anyString(), anyString()))
                .thenReturn(CompletableFuture.completedFuture(null));
        OutboxEvent event = EVENTS.get(name);

        new KafkaOutboxPublisher(kafkaTemplate, jsonMapper, outboxProperty())
                .publish(List.of(new OutboxMessage(
                        901,
                        event.aggregateType(),
                        event.aggregateSeq(),
                        event.userSeq(),
                        event.eventType(),
                        event.payload(),
                        OCCURRED_AT)));

        ArgumentCaptor<String> topic = ArgumentCaptor.captor();
        ArgumentCaptor<String> key = ArgumentCaptor.captor();
        ArgumentCaptor<String> value = ArgumentCaptor.captor();
        verify(kafkaTemplate).send(topic.capture(), key.capture(), value.capture());
        JsonNode contract = contract(name);
        assertThat(topic.getValue()).isEqualTo(contract.get("topic").asString());
        assertThat(key.getValue()).isEqualTo(contract.get("key").asString());
        assertThat(jsonMapper.readTree(value.getValue())).isEqualTo(contract.get("value"));
    }

    @Test
    void 모든_이벤트_종류와_계약_파일을_빠짐없이_검사한다() throws IOException {
        assertThat(EVENTS.values()).extracting(OutboxEvent::eventType).contains(OutboxEventType.values());
        assertThat(names(CONTRACTS)).containsExactlyInAnyOrderElementsOf(EVENTS.keySet());
    }

    /** 컨슈머 그룹 이름이 바뀌면 읽던 위치를 잃는다. 컨슈머를 더하면 받는 쪽 테스트도 더한다 */
    @Test
    void 컨슈머_그룹과_구독하는_토픽이_그대로다() {
        var listeners = new ClassFileImporter()
                .withImportOption(new ImportOption.DoNotIncludeTests()).importPackages("com.stowbase").stream()
                        .map(JavaClass::getMethods)
                        .flatMap(methods -> methods.stream())
                        .flatMap(method -> method.tryGetAnnotationOfType(KafkaListener.class).stream())
                        .map(listener -> listener.groupId() + " <- " + String.join(",", listener.topics()));

        assertThat(listeners)
                .containsExactlyInAnyOrder(
                        "stowbase-docai-extract <- stowbase.resource.content",
                        "stowbase-malware-scan <- stowbase.resource.content",
                        "stowbase-thumbnail-content <- stowbase.resource.content",
                        "stowbase-docai-metadata <- stowbase.resource.metadata",
                        "stowbase-docai-index <- stowbase.document.extracted",
                        "stowbase-docai-label <- stowbase.document.extracted",
                        "stowbase-pii-scan <- stowbase.document.extracted",
                        "stowbase-user-quota <- stowbase.user.quota",
                        "stowbase-mail <- stowbase.mail",
                        "stowbase-thumbnail-request <- stowbase.thumbnail");
    }

    @Test
    void 내용_변경을_추출_악성코드_검사_썸네일이_읽는다() {
        String value = value("content-changed");

        consumersOf(OutboxTopics.RESOURCE_CONTENT).forEach(consumer -> consumer.accept(value));

        verify(extractionService).extract(7, 101L, OCCURRED_AT);
        verify(malwareScanService).scan(7, 101L);
        verify(thumbnailGenerator).generate(7, 101L);
    }

    @Test
    void 추출_완료를_색인_분류_민감정보_검사가_읽는다() {
        String value = value("extracted");

        consumersOf(OutboxTopics.DOCUMENT_EXTRACTED).forEach(consumer -> consumer.accept(value));

        verify(indexingService).index(7, 101L, SOURCE_AT, true);
        verify(labelService).label(7, 101L);
        verify(piiScanService).scan(7, 101L);
    }

    @Test
    void 용량_메일_썸네일_요청을_읽는다() {
        for (String name : List.of("quota-used", "mail-requested", "thumbnail-requested")) {
            consumersOf(EVENTS.get(name).eventType().getTopic()).forEach(consumer -> consumer.accept(value(name)));
        }

        verify(postProcessing).processQuotaIncreaseAndNotify(new PostProcessQuotaChangeDto(7, 8, OCCURRED_AT));
        verify(mailWorker).wake(55L);
        verify(thumbnailGenerator).generate(7, 101L);
    }

    @ParameterizedTest
    @MethodSource("metadataContracts")
    void 이름_위치_삭제_변경을_메타데이터_컨슈머가_읽는다(String name) {
        OutboxMessage message = readMetadata(value(name));

        OutboxEvent event = EVENTS.get(name);
        assertThat(message.outboxSeq()).isEqualTo(901);
        assertThat(message.aggregateType()).isEqualTo(event.aggregateType());
        assertThat(message.aggregateSeq()).isEqualTo(event.aggregateSeq());
        assertThat(message.userSeq()).isEqualTo(event.userSeq());
        assertThat(message.eventType()).isEqualTo(event.eventType());
        assertThat(message.occurredAt()).isEqualTo(OCCURRED_AT);
    }

    static Stream<String> metadataContracts() {
        return contracts().filter(name -> contract(name).get("topic").asString().equals("stowbase.resource.metadata"));
    }

    @Test
    void 메타데이터_payload_에서_이전_소유자와_지운_목록을_읽는다() {
        assertThat(readMetadata(value("moved")).intPayload(OutboxEvent.FROM_USER_SEQ))
                .isEqualTo(8);
        // int 를 넘는 번호와 넘지 않는 번호가 섞여도 모두 long 으로 읽는다
        assertThat(readMetadata(value("purged-resource")).seqList(OutboxEvent.RESOURCE_SEQS))
                .containsExactly(101L, 102L, 3_000_000_000L);
        assertThat(readMetadata(value("purged-user")).isUserAggregate()).isTrue();
    }

    /** 배포 중에 새 WAS 가 필드를 더해 보내도 옛 WAS 의 컨슈머가 멈추지 않는다 */
    @Test
    void 모르는_필드는_무시한다() {
        ObjectNode message = (ObjectNode) contract("extracted").get("value");
        message.put("addedLater", 1);
        ((ObjectNode) message.get("payload")).put("addedLater", "x");

        documentListener().onExtracted(jsonMapper.writeValueAsString(message));

        verify(indexingService).index(7, 101L, SOURCE_AT, true);
        verifyNoMoreInteractions(indexingService);
    }

    static Stream<String> oldContracts() throws IOException {
        return names(CONTRACTS.resolve("old")).stream().map(name -> "old/" + name);
    }

    /** 새 필드가 없는 옛 메시지에서 컨슈머가 실패하지 않는다 */
    @ParameterizedTest
    @MethodSource("oldContracts")
    void 옛_형식의_메시지도_그_토픽의_모든_컨슈머가_읽는다(String name) {
        String value = value(name);
        String topic = contract(name).get("topic").asString();

        assertThatCode(() -> consumersOf(topic).forEach(consumer -> consumer.accept(value)))
                .doesNotThrowAnyException();
    }

    /** 한때 계산값(userAggregate)이 함께 실려 나갔다 */
    @Test
    void 계산값이_실린_옛_메시지에서도_계정_삭제를_알아본다() {
        assertThat(readMetadata(value("old/purged-user-with-user-aggregate")).isUserAggregate())
                .isTrue();
    }

    private List<Consumer<String>> consumersOf(String topic) {
        return switch (topic) {
            case OutboxTopics.RESOURCE_CONTENT ->
                List.of(
                        documentListener()::onContent,
                        new MalwareEventListener(jsonMapper, malwareScanService)::onContent,
                        thumbnailListener()::onContent);
            case OutboxTopics.RESOURCE_METADATA -> List.of(documentListener()::onMetadata);
            case OutboxTopics.DOCUMENT_EXTRACTED ->
                List.of(
                        documentListener()::onExtracted,
                        new DocumentLabelListener(jsonMapper, labelService)::onExtracted,
                        new PiiEventListener(jsonMapper, piiScanService)::onExtracted);
            case OutboxTopics.USER_QUOTA -> List.of(new QuotaEventListener(jsonMapper, postProcessing)::onQuotaUsed);
            case OutboxTopics.MAIL -> List.of(new NotificationEventListener(jsonMapper, mailWorker)::onMail);
            case OutboxTopics.THUMBNAIL -> List.of(thumbnailListener()::onRequest);
            default -> throw new IllegalArgumentException("unknown topic: " + topic);
        };
    }

    private OutboxMessage readMetadata(String value) {
        documentListener().onMetadata(value);
        ArgumentCaptor<OutboxMessage> message = ArgumentCaptor.captor();
        verify(metadataService, atLeastOnce()).apply(message.capture());
        return message.getValue();
    }

    private DocumentEventListener documentListener() {
        return new DocumentEventListener(jsonMapper, extractionService, indexingService, metadataService);
    }

    private ThumbnailEventListener thumbnailListener() {
        return new ThumbnailEventListener(jsonMapper, thumbnailGenerator);
    }

    private static OutboxProperty outboxProperty() {
        return new OutboxProperty(
                Duration.ofSeconds(1), 500, Duration.ofSeconds(10), Duration.ofSeconds(1), Duration.ofDays(3));
    }

    private static String value(String name) {
        return contract(name).get("value").toString();
    }

    private static List<String> names(Path directory) throws IOException {
        try (Stream<Path> files = Files.list(directory)) {
            return files.map(file -> file.getFileName().toString())
                    .filter(name -> name.endsWith(".json"))
                    .map(name -> name.substring(0, name.length() - ".json".length()))
                    .toList();
        }
    }

    private static JsonNode contract(String name) {
        try {
            return JsonMapper.shared().readTree(Files.readString(CONTRACTS.resolve(name + ".json")));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
