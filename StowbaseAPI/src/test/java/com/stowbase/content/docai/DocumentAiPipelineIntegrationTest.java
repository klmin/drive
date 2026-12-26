package com.stowbase.content.docai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

import com.stowbase.common.StowbaseFixtures;
import com.stowbase.common.StowbaseIntegrationTest;
import com.stowbase.common.TestKafkaContainer;
import com.stowbase.common.exception.ApiRuntimeException;
import com.stowbase.common.file.model.FileData;
import com.stowbase.common.outbox.model.OutboxEvent;
import com.stowbase.common.outbox.service.OutboxAppender;
import com.stowbase.content.docai.assistant.AssistantService;
import com.stowbase.content.docai.assistant.AssistantViews.SourceView;
import com.stowbase.content.docai.assistant.search.FileSearchCriteria;
import com.stowbase.content.docai.exception.DocumentAiErrorCode;
import com.stowbase.content.docai.extract.ExtractedText;
import com.stowbase.content.docai.index.ChunkHit;
import com.stowbase.content.docai.index.DocumentIndexingService;
import com.stowbase.content.docai.index.FileMatch;
import com.stowbase.content.docai.index.IndexedFile;
import com.stowbase.content.docai.index.NoEmbedder;
import com.stowbase.content.docai.index.OpenSearchIndex;
import com.stowbase.content.docai.index.SearchIndex;
import com.stowbase.content.docai.index.SearchScope;
import com.stowbase.content.docai.index.SimilarFile;
import com.stowbase.content.docai.metrics.DocumentAiMetrics;
import com.stowbase.content.docai.model.DocumentIndexState;
import com.stowbase.content.docai.ocr.OcrFixtures;
import com.stowbase.content.docai.qa.DocumentQaService;
import com.stowbase.content.docai.qa.QaAnswer;
import com.stowbase.content.docai.qa.QaSource;
import com.stowbase.content.docai.qa.QaStatus;
import com.stowbase.content.docai.repository.DocumentRepository;
import com.stowbase.content.docai.similar.DocumentSimilarityService;
import com.stowbase.content.docai.similar.SimilarStatus;
import com.stowbase.content.docai.similar.SimilarView;
import com.stowbase.content.docai.source.DocumentSource;
import com.stowbase.content.docai.source.DocumentSourceReader;
import com.stowbase.content.docai.summary.DocumentSummaryService;
import com.stowbase.content.docai.summary.SummaryStatus;
import com.stowbase.content.docai.summary.SummaryView;
import com.stowbase.content.docai.tenant.DocumentAiTenantPolicy;
import com.stowbase.content.pii.backfill.PiiBackfillService;
import com.stowbase.drive.application.resource.ResourceUseCase;
import com.stowbase.drive.application.resource.command.ResourceSearchCommand;
import com.stowbase.drive.partition.PartitionKey;
import com.stowbase.drive.resource.enums.ResourceSearchType;
import com.stowbase.drive.resource.service.ResourceService;
import com.stowbase.drive.storage.service.StorageService;
import com.stowbase.identity.user.enums.RoleType;
import com.stowbase.platform.systemconfig.service.SystemConfigService;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.ToLongFunction;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.kafka.KafkaContainer;
import tools.jackson.databind.JsonNode;

/**
 * 문서 AI 파이프라인 E2E — outbox → relay → Kafka → 추출 → 색인(OpenSearch) → 메타 반영.
 * <p>
 * 워커가 다른 스레드·트랜잭션에서 돌므로 데이터는 커밋하고 {@link #cleanUp()} 에서 직접 지운다(공용 테스트 DB 를 V1 시드 상태로 돌려 놓는다).
 * 임베딩은 외부 호출 없는 해시 임베더. OpenSearch 이미지는 {@code -Dstowbase.test.opensearch.image} 로 바꿀 수 있다(nori 없으면 cjk 분석기).
 */
@StowbaseIntegrationTest
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class DocumentAiPipelineIntegrationTest {

    private static final Duration WAIT = Duration.ofSeconds(60);

    static final KafkaContainer KAFKA = TestKafkaContainer.create();

    @SuppressWarnings("resource")
    static final GenericContainer<?> OPENSEARCH = new GenericContainer<>(
                    System.getProperty("stowbase.test.opensearch.image", "opensearchproject/opensearch:3.3.2"))
            .withEnv(Map.of(
                    "discovery.type", "single-node",
                    "DISABLE_SECURITY_PLUGIN", "true",
                    "DISABLE_INSTALL_DEMO_CONFIG", "true",
                    // 개발 PC·CI 디스크가 85% 를 넘으면 인덱스 생성이 막힌다 — 테스트에서는 워터마크 검사를 끈다
                    "cluster.routing.allocation.disk.threshold_enabled", "false",
                    "OPENSEARCH_JAVA_OPTS", "-Xms512m -Xmx512m"))
            .withExposedPorts(9200)
            .waitingFor(Wait.forHttp("/_cluster/health").forPort(9200).forStatusCode(200))
            .withStartupTimeout(Duration.ofMinutes(3));

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        KAFKA.start();
        OPENSEARCH.start();
        registry.add("spring.kafka.bootstrap-servers", KAFKA::getBootstrapServers);
        registry.add("spring.kafka.admin.auto-create", () -> "true");
        registry.add("stowbase.document.worker.enabled", () -> "true");
        registry.add("stowbase.document.embedding.provider", () -> "hash");
        registry.add("stowbase.document.embedding.dimensions", () -> "64");
        // 64차원 해시 벡터는 낱말이 달라도 슬롯이 겹쳐 유사도가 꽤 나온다 — 하한이 OpenSearch 에서 실제로 걸리는지만 보도록 높게
        registry.add("stowbase.document.qa.min-similarity", () -> "0.9");
        registry.add("stowbase.document.similar.min-similarity", () -> "0.95");
        registry.add("stowbase.document.chunk.size-tokens", () -> "40");
        registry.add("stowbase.document.chunk.overlap-tokens", () -> "5");
        registry.add(
                "stowbase.document.index.url",
                () -> "http://" + OPENSEARCH.getHost() + ":" + OPENSEARCH.getMappedPort(9200));
        registry.add("stowbase.document.index.name", () -> "stowbase-docs-it");
        registry.add("stowbase.document.index.alias", () -> "stowbase-docs-it-alias");
        registry.add("stowbase.document.index.refresh-on-write", () -> "true");
        registry.add("stowbase.document.topic.partitions", () -> "1");
        registry.add("stowbase.document.topic.retry-attempts", () -> "1");
        registry.add("stowbase.document.topic.retry-initial-interval", () -> "100ms");
        registry.add("stowbase.outbox.relay-interval", () -> "200ms");
        registry.add("stowbase.document.ocr.enabled", () -> "true");
        registry.add("stowbase.document.search.enabled", () -> "true");
        registry.add("stowbase.document.assistant.search.enabled", () -> "true");
    }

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

    @Autowired
    SearchIndex searchIndex;

    @Autowired
    ResourceService resourceService;

    @Autowired
    DocumentSummaryService summaryService;

    @Autowired
    DocumentQaService qaService;

    @Autowired
    AssistantService assistantService;

    @Autowired
    DocumentSimilarityService similarityService;

    @Autowired
    DocumentSourceReader sourceReader;

    @Autowired
    DocumentAiTenantPolicy tenantPolicy;

    @Autowired
    PiiBackfillService piiBackfillService;

    @Autowired
    DocumentRepository documentRepository;

    @Autowired
    DocumentAiMetrics metrics;

    @Autowired
    ResourceUseCase resourceUseCase;

    private final List<String> storageKeys = new ArrayList<>();
    private int user;
    /** 공유해 주는 다른 사용자(같은 테넌트) */
    private int other;
    /** 문서 AI 는 끄고 민감정보 탐지만 켠 테넌트와 그 사용자 */
    private int piiTenant;

    private int piiUser;

    @BeforeAll
    void setUp() {
        user = tx.execute(s -> StowbaseFixtures.of(jdbc).user(StowbaseFixtures.DEFAULT_TENANT, RoleType.USER, "docai"));
        other = tx.execute(
                s -> StowbaseFixtures.of(jdbc).user(StowbaseFixtures.DEFAULT_TENANT, RoleType.USER, "docai-other"));
        tx.executeWithoutResult(s -> systemConfigService.upsertDocumentAiStatus(
                StowbaseFixtures.DEFAULT_TENANT, true, StowbaseFixtures.ADMIN));
        piiTenant = tx.execute(s -> jdbc.queryForObject(
                "INSERT INTO tb_tenant (tenant_name, tenant_type, user_mode, status, login_type, domain, subdomain, register_user_seq) "
                        + "VALUES ('민감정보 탐지 테넌트', 'SYSTEM_MANAGED', 'MULTI', 'ACTIVE', 'LOCAL', ?, ?, ?) RETURNING tenant_seq",
                Integer.class,
                "pii-" + UUID.randomUUID() + ".stowbase.test",
                "pii-" + UUID.randomUUID(),
                StowbaseFixtures.SUPER_ADMIN));
        piiUser = tx.execute(s -> StowbaseFixtures.of(jdbc).user(piiTenant, RoleType.USER, "pii"));
        tx.executeWithoutResult(s -> systemConfigService.upsertPiiScanStatus(piiTenant, true, StowbaseFixtures.ADMIN));
    }

    @AfterAll
    void cleanUp() {
        tx.executeWithoutResult(s -> {
            for (int seq : List.of(user, other, piiUser)) {
                for (String table : List.of(
                        "tb_share_target",
                        "tb_share",
                        "tb_pii_scan",
                        "tb_document_chunk",
                        "tb_document_summary",
                        "tb_document_index",
                        "tb_ocr_turn",
                        "tb_ai_conversation",
                        "tb_resource",
                        "tb_user_role",
                        "tb_user")) {
                    jdbc.update("DELETE FROM " + table + " WHERE user_seq = ?", seq);
                }
            }
            jdbc.update("DELETE FROM tb_outbox_event");
            jdbc.update(
                    "DELETE FROM tb_system_config WHERE tenant_seq = ? AND setting_key = 'document_ai_status'",
                    StowbaseFixtures.DEFAULT_TENANT);
            jdbc.update("DELETE FROM tb_system_config WHERE tenant_seq = ?", piiTenant);
            jdbc.update("DELETE FROM tb_tenant WHERE tenant_seq = ?", piiTenant);
        });
        storageKeys.forEach(storageService::delete);
    }

    @Test
    void 파일_수명주기가_색인에_반영된다() {
        long folderA = commit(f -> f.folder(user, null, "A"));
        long folderB = commit(f -> f.folder(user, null, "B"));
        long file = commit(f -> f.file(user, folderA, "report.txt"));
        String body =
                "3분기 매출 보고서입니다. 클라우드 드라이브 매출이 전년 대비 크게 늘었습니다.\n\n" + "다음 분기에는 문서 AI 기능을 출시할 예정입니다. 요약과 질의응답을 제공합니다.";
        attachContent(file, body);

        // 업로드 → 추출 → 색인
        emit(OutboxEvent.contentChanged(user, file));
        awaitStatus(file, "INDEXED");
        Map<String, Object> indexed = jdbc.queryForMap(
                "SELECT chunk_count, embedding_model, attempt FROM tb_document_index WHERE user_seq = ? AND resource_seq = ?",
                user,
                file);
        assertThat((Integer) indexed.get("chunk_count")).isGreaterThan(1);
        assertThat(indexed.get("embedding_model")).isEqualTo("local-hash-bigram#2"); // 모델 # 색인 형식 판
        await().atMost(WAIT).untilAsserted(() -> {
            JsonNode fileDoc = fileDoc(file);
            assertThat(fileDoc.path("name").asString()).isEqualTo("report.txt");
            assertThat(strings(fileDoc.path("ancestor_seqs"))).containsExactly(String.valueOf(folderA));
            assertThat(countDocs(file)).isEqualTo(1 + (Integer) indexed.get("chunk_count"));
            assertThat(fileDoc.path("embedding").size()).isEqualTo(64); // 파일 대표 벡터(유사 문서)
        });
        assertThat(contentHits("매출")).contains(String.valueOf(file));

        // 같은 내용의 중복 이벤트 — 다시 처리하지 않는다(멱등)
        emit(OutboxEvent.contentChanged(user, file));
        awaitOutboxDrained();
        assertThat(jdbc.queryForObject(
                        "SELECT attempt FROM tb_document_index WHERE user_seq = ? AND resource_seq = ?",
                        Integer.class,
                        user,
                        file))
                .isEqualTo(indexed.get("attempt"));

        // 이름 변경
        commitSql(
                "UPDATE tb_resource SET resource_name = 'q3-report.txt' WHERE user_seq = ? AND resource_seq = ?",
                user,
                file);
        emit(OutboxEvent.renamed(user, file));
        await().atMost(WAIT)
                .untilAsserted(
                        () -> assertThat(fileDoc(file).path("name").asString()).isEqualTo("q3-report.txt"));

        // 폴더 이동(A → B 아래) — 하위 문서 전체의 상위 경로가 바뀐다
        commitSql(
                "UPDATE tb_resource SET parent_folder_seq = ?, full_path_seq = ? WHERE user_seq = ? AND resource_seq = ?",
                folderB,
                folderB + "/" + folderA + "/",
                user,
                folderA);
        emit(OutboxEvent.moved(user, folderA, user));
        await().atMost(WAIT)
                .untilAsserted(() -> assertThat(allDocs(file))
                        .allSatisfy(doc -> assertThat(strings(doc.path("ancestor_seqs")))
                                .containsExactly(String.valueOf(folderB), String.valueOf(folderA))));

        // 휴지통 — 검색에서 빠진다. PG 청크는 남아 복원 때 재추출 없이 다시 색인한다
        commitSql("UPDATE tb_resource SET is_delete = 'Y' WHERE user_seq = ? AND resource_seq = ?", user, file);
        emit(OutboxEvent.trashed(user, file));
        await().atMost(WAIT).untilAsserted(() -> assertThat(countDocs(file)).isZero());

        commitSql("UPDATE tb_resource SET is_delete = 'N' WHERE user_seq = ? AND resource_seq = ?", user, file);
        emit(OutboxEvent.restored(user, file));
        await().atMost(WAIT)
                .untilAsserted(() -> assertThat(countDocs(file)).isEqualTo(1 + (Integer) indexed.get("chunk_count")));

        // 영구 삭제 — 색인과 PG 파생 데이터 모두 지운다
        commitSql("DELETE FROM tb_resource WHERE user_seq = ? AND resource_seq = ?", user, file);
        emit(OutboxEvent.purged(user, file, List.of(file)));
        await().atMost(WAIT).untilAsserted(() -> {
            assertThat(countDocs(file)).isZero();
            assertThat(jdbc.queryForObject(
                            "SELECT count(*) FROM tb_document_chunk WHERE user_seq = ? AND resource_seq = ?",
                            Long.class,
                            user,
                            file))
                    .isZero();
            assertThat(jdbc.queryForObject(
                            "SELECT count(*) FROM tb_document_index WHERE user_seq = ? AND resource_seq = ?",
                            Long.class,
                            user,
                            file))
                    .isZero();
        });
    }

    @Test
    void 민감정보_탐지만_켠_테넌트는_추출해서_검사하고_임베딩하지_않는다() {
        long file = commit(f -> f.file(piiUser, null, "employees.txt"));
        attachContent(
                piiUser, file, "직원 명부\n\n홍길동 주민등록번호 900101-1234568, 연락처 010-1234-5678\n\n급여 계좌 신한은행 110-123-456789");
        long clean = commit(f -> f.file(piiUser, null, "notice.txt"));
        attachContent(piiUser, clean, "사내 공지입니다. 12월 31일은 휴무입니다.");

        emit(OutboxEvent.contentChanged(piiUser, file));
        emit(OutboxEvent.contentChanged(piiUser, clean));

        await().atMost(WAIT).untilAsserted(() -> {
            assertThat(piiScan(file)).containsExactly("HIGH");
            assertThat(piiScan(clean)).containsExactly("NONE");
        });
        assertThat(jdbc.queryForObject(
                        "SELECT counts::text FROM tb_pii_scan WHERE user_seq = ? AND resource_seq = ?",
                        String.class,
                        piiUser,
                        file))
                .contains("\"RRN\": 1", "\"PHONE\": 1", "\"ACCOUNT\": 1");
        // 본문은 PG 에만 — 문서 AI 가 꺼진 테넌트라 색인(임베딩 API)으로 넘어가지 않는다
        awaitOutboxDrained();
        awaitStatus(piiUser, file, "EXTRACTED");
        assertThat(countDocs(file)).isZero();
    }

    @Test
    void 지원하지_않는_형식과_빈_본문은_상태로_남는다() {
        long image = commit(f -> f.file(user, null, "unsupported.zip"));
        attachContent(image, "not a document");
        long empty = commit(f -> f.file(user, null, "empty.txt"));
        attachContent(empty, "   ");

        emit(OutboxEvent.contentChanged(user, image));
        emit(OutboxEvent.contentChanged(user, empty));

        awaitStatus(image, "UNSUPPORTED");
        awaitStatus(empty, "FAILED");
    }

    @Test
    void 스캔한_이미지는_OCR_로_읽어_색인한다() throws Exception {
        OcrFixtures.assumeEngine();
        long image = commit(f -> f.file(user, null, "scan.png"));
        attachContent(user, image, OcrFixtures.png("Zephyr Contract Scan"));

        // 파이프라인보다 먼저 요약을 누르면 기다리라고 한다
        assertThat(summaryService.generate(user, image, user).status()).isEqualTo(SummaryStatus.RECOGNIZING);

        awaitStatus(image, "INDEXED");
        assertThat(summaryService.generate(user, image, user).summary()).contains("Zephyr Contract Scan");
    }

    @Test
    void 쪽_번호만_읽혔던_글꼴이_깨진_PDF_는_백필로_OCR_해_본문과_요약을_바꾼다() throws Exception {
        OcrFixtures.assumeEngine();
        long file = commit(f -> f.file(user, null, "broken-font.pdf"));
        attachContent(user, file, OcrFixtures.unmappedPdf("Zephyr Contract Broken", "- 1 -"));
        emit(OutboxEvent.contentChanged(user, file));
        awaitStatus(file, "INDEXED");
        // 도입 전 상태: 쪽 번호만 읽혔고 그것으로 요약했다
        commitSql("UPDATE tb_document_chunk SET content = '- 1 -' WHERE user_seq = ? AND resource_seq = ?", user, file);
        commitSql("UPDATE tb_document_index SET text_format = 2 WHERE user_seq = ? AND resource_seq = ?", user, file);
        assertThat(summaryService.generate(user, file, user).summary()).doesNotContain("Zephyr");

        emit(OutboxEvent.contentChanged(user, file)); // 백필과 같은 이벤트

        await().atMost(WAIT)
                .untilAsserted(() -> assertThat(jdbc.queryForMap(
                                "SELECT status, text_format FROM tb_document_index WHERE user_seq = ? AND resource_seq = ?",
                                user,
                                file))
                        .containsEntry("status", "INDEXED")
                        .containsEntry("text_format", DocumentIndexState.TEXT_FORMAT));
        assertThat(summaryService.generate(user, file, user).summary()).contains("Zephyr Contract Broken");
        assertThat(jdbc.queryForList(
                        "SELECT content FROM tb_document_chunk WHERE user_seq = ? AND resource_seq = ? ORDER BY chunk_no",
                        String.class,
                        user,
                        file))
                .hasSize(2)
                .last()
                .isEqualTo("- 1 -"); // OCR 청크 뒤에 추출기가 읽은 글이 남는다
    }

    @Test
    void 일부_쪽만_스캔한_PDF_는_읽힌_쪽을_먼저_쓰고_OCR_이_끝나면_이어_붙인다() throws Exception {
        OcrFixtures.assumeEngine();
        long file = commit(f -> f.file(user, null, "partly-scanned.pdf"));
        String body = "Zephyr Contract main text that the extractor reads without any recognition.";
        attachContent(user, file, OcrFixtures.mixedPdf(body, "", OcrFixtures.SCANNED + "Appendix Signed"));

        // 파이프라인보다 먼저 요약을 눌러도 읽힌 쪽으로 만든다
        assertThat(summaryService.generate(user, file, user).summary()).contains("Zephyr Contract main text");

        await().atMost(WAIT)
                .untilAsserted(() -> assertThat(jdbc.queryForMap(
                                "SELECT status, text_format, truncated, ocr_pages FROM tb_document_index WHERE user_seq = ? AND resource_seq = ?",
                                user,
                                file))
                        .containsEntry("status", "INDEXED")
                        .containsEntry("text_format", DocumentIndexState.TEXT_FORMAT)
                        .containsEntry("truncated", false)
                        .containsEntry("ocr_pages", null));
        assertThat(jdbc.queryForList(
                        "SELECT content, page_no FROM tb_document_chunk WHERE user_seq = ? AND resource_seq = ? ORDER BY chunk_no",
                        user,
                        file))
                .containsExactly(
                        Map.of("content", body, "page_no", 1), Map.of("content", "Appendix Signed", "page_no", 3));
        assertThat(summaryService.find(user, file).status()).isEqualTo(SummaryStatus.NOT_GENERATED);
    }

    @Test
    void 탐지만_켠_테넌트가_OCR_이_없던_때_올린_이미지는_백필로_읽어_검사한다() throws Exception {
        OcrFixtures.assumeEngine();
        long image = commit(f -> f.file(piiUser, null, "old-scan.png"));
        attachContent(piiUser, image, OcrFixtures.png("RRN 900101-1234568"));
        commitSql(
                "INSERT INTO tb_document_index (user_seq, resource_seq, version_number, content_key, status, update_date) "
                        + "SELECT user_seq, resource_seq, 1, resource_save_name, 'UNSUPPORTED', now() FROM tb_resource "
                        + "WHERE user_seq = " + piiUser + " AND resource_seq = " + image);

        piiBackfillService.enqueueTenant(piiTenant);

        await().atMost(WAIT).untilAsserted(() -> assertThat(piiScan(image)).hasSize(1));
        awaitStatus(piiUser, image, "EXTRACTED");
        assertThat(ocrTurns(piiUser)).isEqualTo(1);
    }

    @Test
    void 요약은_필요하면_그_자리에서_추출하고_내용별로_캐시한다() {
        long file = commit(f -> f.file(user, null, "plan.txt"));
        attachContent(file, "내년 사업 계획입니다. 신규 고객 100곳을 목표로 합니다.\n\n예산은 작년보다 20% 늘립니다.");
        // 이벤트 없이 바로 요약 — 파이프라인보다 먼저 누른 경우

        assertThat(summaryService.find(user, file).status()).isEqualTo(SummaryStatus.NOT_GENERATED);
        SummaryView first = summaryService.generate(user, file, user);

        assertThat(first.status()).isEqualTo(SummaryStatus.READY);
        assertThat(first.summary()).contains("내년 사업 계획입니다.");
        assertThat(first.model()).isEqualTo("local-extractive");
        assertThat(summaryService.generate(user, file, user).generatedAt()).isEqualTo(first.generatedAt()); // 캐시
        assertThat(summaryService.find(user, file).summary()).isEqualTo(first.summary());

        // 덮어쓰기(같은 버전 번호, 새 내용 key) — 옛 요약을 쓰지 않는다
        attachContent(file, "완전히 다른 내용으로 바뀌었습니다.");
        assertThat(summaryService.find(user, file).status()).isEqualTo(SummaryStatus.NOT_GENERATED);
        assertThat(summaryService.generate(user, file, user).summary()).contains("완전히 다른 내용");

        long image = commit(f -> f.file(user, null, "archive.zip"));
        attachContent(image, "binary");
        assertThat(summaryService.generate(user, image, user).status()).isEqualTo(SummaryStatus.UNSUPPORTED);
    }

    @Test
    void 질문은_볼_수_있는_문서에서만_근거를_찾는다() {
        String topic = "오로라프로젝트 출시 일정";
        long mine = commit(f -> f.file(user, null, "mine.txt"));
        long sharedFolder = commit(f -> f.folder(other, null, "공유폴더"));
        long inSharedFolder = commit(f -> f.file(other, sharedFolder, "child.txt"));
        long direct = commit(f -> f.file(other, null, "direct.txt"));
        long expired = commit(f -> f.file(other, null, "expired.txt"));
        long notShared = commit(f -> f.file(other, null, "private.txt"));
        long trashedLate = commit(f -> f.file(other, null, "trashed.txt"));
        commit(f -> f.shareWith(other, sharedFolder, user, StowbaseFixtures.Perm.VIEW));
        commit(f -> f.shareWith(other, direct, user, StowbaseFixtures.Perm.VIEW));
        commit(f -> f.shareWith(other, trashedLate, user, StowbaseFixtures.Perm.VIEW));
        long expiredShare = commit(f -> f.shareWith(other, expired, user, StowbaseFixtures.Perm.VIEW));
        commitSql(
                "UPDATE tb_share SET expire_date = CURRENT_TIMESTAMP - interval '1 day' WHERE user_seq = ? AND share_seq = ?",
                other,
                expiredShare);

        Map<Long, Integer> owners = Map.of(
                mine, user, inSharedFolder, other, direct, other, expired, other, notShared, other, trashedLate, other);
        owners.forEach((file, owner) -> {
            attachContent(owner, file, topic + "은 다음 달입니다. 파일 " + file);
            emit(OutboxEvent.contentChanged(owner, file));
        });
        owners.forEach((file, owner) -> awaitStatus(owner, file, "INDEXED"));
        // 색인은 아직 모르는 휴지통 이동(이벤트 전) — PG 권한 재확인이 거른다
        commitSql("UPDATE tb_resource SET is_delete = 'Y' WHERE user_seq = ? AND resource_seq = ?", other, trashedLate);

        QaAnswer answer = qaService.ask(user, StowbaseFixtures.DEFAULT_TENANT, topic);

        assertThat(answer.status()).isEqualTo(QaStatus.ANSWERED);
        assertThat(answer.model()).isEqualTo("local-extractive");
        // 권한은 근거 목록으로 본다(출처는 답변이 인용한 것만 — 발췌 답변기는 상위 3개만 인용한다).
        // 같은 클래스의 다른 테스트가 남긴 내 문서도 후보가 될 수 있어(해시 임베딩은 의미가 없다) 포함·제외로 본다
        List<ChunkHit> evidences = qaService.evidences(user, StowbaseFixtures.DEFAULT_TENANT, topic);
        assertThat(evidences)
                .extracting(ChunkHit::resourceSeq)
                .contains(mine, inSharedFolder, direct)
                .doesNotContain(expired, notShared, trashedLate);
        assertThat(evidences)
                .filteredOn(hit -> hit.resourceSeq() == direct)
                .extracting(ChunkHit::driveUserSeq)
                .containsExactly(other);
        assertThat(answer.sources())
                .isNotEmpty()
                .allSatisfy(source ->
                        assertThat(evidences).extracting(ChunkHit::resourceSeq).contains(source.resourceSeq()));
        assertThat(answer.answer()).contains(topic, "[1]");

        // 공유받은 사람이 아니면 남의 문서는 근거가 되지 않는다
        assertThat(qaService.ask(other, StowbaseFixtures.DEFAULT_TENANT, topic).sources())
                .extracting(QaSource::resourceSeq)
                .doesNotContain(mine);
    }

    @Test
    void 어느_문서와도_관련_없는_질문은_근거_없음으로_LLM_을_부르지_않는다() {
        long file = commit(f -> f.file(user, null, "unrelated.txt"));
        attachContent(user, file, "분기 매출 보고서 초안입니다.");
        emit(OutboxEvent.contentChanged(user, file));
        awaitStatus(user, file, "INDEXED");

        // kNN 은 관련이 없어도 가장 가까운 청크를 돌려준다 — 유사도 하한(min_score)이 없으면 이 질문에도 근거가 붙는다
        assertThat(qaService
                        .ask(user, StowbaseFixtures.DEFAULT_TENANT, "xqzv wplk")
                        .status())
                .isEqualTo(QaStatus.NO_SOURCES);
        // 흔한 낱말 하나(매출)만 겹치는 질문도 키워드 후보가 되지 않는다(낱말 비율)
        QaAnswer answer = qaService.ask(user, StowbaseFixtures.DEFAULT_TENANT, "화성 탐사선 발사 매출 일정");

        assertThat(answer.status()).isEqualTo(QaStatus.NO_SOURCES);
        // 낱말 3개면 2개가 맞아야 한다 — 비율을 33% 이하로 내리면 하나(sales)만 겹쳐도 통과한다(영문이라 분석기와 무관하게 낱말 3개)
        long english = commit(f -> f.file(user, null, "unrelated-en.txt"));
        attachContent(user, english, "sales report draft for the second quarter with regional numbers and notes");
        emit(OutboxEvent.contentChanged(user, english));
        awaitStatus(user, english, "INDEXED");
        assertThat(qaService
                        .ask(user, StowbaseFixtures.DEFAULT_TENANT, "walrus sales trombone")
                        .status())
                .isEqualTo(QaStatus.NO_SOURCES);
        assertThat(qaService.evidences(user, StowbaseFixtures.DEFAULT_TENANT, "walrus sales report", Set.of()))
                .extracting(ChunkHit::resourceSeq)
                .contains(english);
    }

    @Test
    void 범위를_정하면_그_폴더_아래와_고른_파일에서만_근거를_찾고_권한_필터는_그대로다() {
        String topic = "펠리컨작전 예산 배정";
        long folder = commit(f -> f.folder(user, null, "범위폴더"));
        long sub = commit(f -> f.folder(user, folder, "하위"));
        long inSub = commit(f -> f.file(user, sub, "in-sub.txt"));
        long outside = commit(f -> f.file(user, null, "outside.txt"));
        long picked = commit(f -> f.file(user, null, "picked.txt"));
        long othersFolder = commit(f -> f.folder(other, null, "남의폴더"));
        long inOthersFolder = commit(f -> f.file(other, othersFolder, "others.txt"));
        Map<Long, Integer> owners = Map.of(inSub, user, outside, user, picked, user, inOthersFolder, other);
        owners.forEach((file, owner) -> {
            attachContent(owner, file, topic + " 문서입니다. 파일 " + file);
            emit(OutboxEvent.contentChanged(owner, file));
        });
        owners.forEach((file, owner) -> awaitStatus(owner, file, "INDEXED"));

        assertThat(qaService.evidences(user, StowbaseFixtures.DEFAULT_TENANT, topic, Set.of(folder, picked)))
                .extracting(ChunkHit::resourceSeq)
                .containsOnly(inSub, picked);
        // 범위는 좁히기만 한다 — 공유받지 않은 남의 폴더를 범위로 넣어도 그 안을 볼 수 없다
        assertThat(qaService.evidences(user, StowbaseFixtures.DEFAULT_TENANT, topic, Set.of(othersFolder)))
                .isEmpty();

        // 대화: 범위를 정해 만들고, 이어 묻고, 다시 연다
        var started = assistantService.start(
                user, StowbaseFixtures.DEFAULT_TENANT, topic, null, List.of(new PartitionKey(user, folder)));
        assertThat(started.turn().turn().status()).isEqualTo(QaStatus.ANSWERED);
        assertThat(started.turn().sources()).extracting(SourceView::resourceSeq).containsOnly(inSub);
        long conversation = started.conversation().conversationSeq();
        var streamed = new ArrayList<String>();
        var reply = assistantService.reply(
                user, StowbaseFixtures.DEFAULT_TENANT, conversation, topic + " 다시", null, streamed::add);
        assertThat(String.join("", streamed))
                .as("흘려 준 글자와 저장한 답이 같다")
                .isEqualTo(reply.turn().answer());
        assertThat(reply.sources()).extracting(SourceView::resourceSeq).containsOnly(inSub);

        // 찾기(칩 재검색 — 해시 제공자라 라우터는 늘 묻기를 고른다): 기존 전체 검색으로, 대화 범위 안에서 본문이 맞은 파일만
        var found = assistantService.reply(
                user,
                StowbaseFixtures.DEFAULT_TENANT,
                conversation,
                null,
                new FileSearchCriteria("펠리컨작전", null, null, null, List.of(), null, null, null, null, null));
        assertThat(found.turn().status()).isEqualTo(QaStatus.FILES);
        assertThat(found.turn().question()).isEmpty(); // 칩 재검색 — 화면은 "조건을 바꿔 다시 찾기"로 보여 준다
        assertThat(found.turn().searchQuestion()).isEqualTo("펠리컨작전");
        assertThat(found.files()).extracting(f -> f.hit().resourceSeq()).containsExactly(inSub);
        assertThat(found.files().getFirst().hit().contentHighlight()).contains("<em>");

        var detail = assistantService.get(user, conversation);
        assertThat(detail.conversation().turnCount()).isEqualTo(3);
        assertThat(detail.scope()).extracting(s -> s.item().name()).containsExactly("범위폴더");
        assertThat(detail.turns()).extracting(t -> t.turn().question()).containsExactly(topic, topic + " 다시", "");
        assertThat(detail.turns().getLast().files())
                .extracting(f -> f.hit().name())
                .containsExactly("in-sub.txt");
        assertThatThrownBy(() -> assistantService.get(other, conversation)).isInstanceOf(ApiRuntimeException.class);
        // 남의 폴더는 범위로 고를 수 없다
        assertThatThrownBy(() -> assistantService.start(
                        user,
                        StowbaseFixtures.DEFAULT_TENANT,
                        topic,
                        null,
                        List.of(new PartitionKey(other, othersFolder))))
                .hasFieldOrPropertyWithValue("code", DocumentAiErrorCode.SCOPE_FORBIDDEN);
    }

    @Test
    void 유사_문서는_내용이_가까운_볼_수_있는_파일만_준다() {
        String body = "남극 세종기지 겨울 보급 계획서. 연료와 식량을 쇄빙선으로 실어 나른다.";
        long base = commit(f -> f.file(user, null, "보급계획.txt"));
        long sharedCopy = commit(f -> f.file(other, null, "보급계획-사본.txt"));
        long privateCopy = commit(f -> f.file(other, null, "보급계획-비공개.txt"));
        long different = commit(f -> f.file(user, null, "menu.txt"));
        commit(f -> f.shareWith(other, sharedCopy, user, StowbaseFixtures.Perm.VIEW));
        Map<Long, String> bodies = Map.of(
                base,
                body,
                sharedCopy,
                body,
                privateCopy,
                body,
                different,
                "Lunch menu for the cafeteria: kimchi stew, rice and fried eggs.");
        Map<Long, Integer> owners = Map.of(base, user, sharedCopy, other, privateCopy, other, different, user);
        owners.forEach((file, owner) -> {
            attachContent(owner, file, bodies.get(file));
            emit(OutboxEvent.contentChanged(owner, file));
        });
        owners.forEach((file, owner) -> awaitStatus(owner, file, "INDEXED"));

        SimilarView view = similarityService.find(user, base, user);

        assertThat(view.status()).isEqualTo(SimilarStatus.READY);
        // 자기 자신·공유받지 않은 남의 파일·내용이 먼 파일은 빠진다
        assertThat(view.files()).extracting(SimilarFile::resourceSeq).containsExactly(sharedCopy);
        assertThat(view.files().getFirst().driveUserSeq()).isEqualTo(other);
        assertThat(view.files().getFirst().similarity()).isGreaterThan(0.99);
    }

    @Test
    void 대표_벡터가_없던_형식으로_색인된_파일은_백필로_다시_색인된다() {
        long file = commit(f -> f.file(user, null, "legacy.txt"));
        attachContent(file, "유사 문서 도입 전에 색인된 파일입니다.");
        emit(OutboxEvent.contentChanged(user, file));
        awaitStatus(file, "INDEXED");
        // 도입 전 형식: FILE 문서에 대표 벡터가 없고 상태에는 모델 이름만 남아 있다
        DocumentSource source = sourceReader.find(user, file).orElseThrow();
        searchIndex.replaceDocument(
                IndexedFile.of(source, DocumentIndexingService.contentRev(source.storageKey())), null, List.of());
        commitSql(
                "UPDATE tb_document_index SET embedding_model = 'local-hash-bigram' WHERE user_seq = ? AND resource_seq = ?",
                user,
                file);
        assertThat(similarityService.find(user, file, user).status()).isEqualTo(SimilarStatus.NOT_INDEXED);

        // 백필과 같은 이벤트 — 추출은 건너뛰고(Tika 재실행 없음) 색인만 다시 한다
        emit(OutboxEvent.contentChanged(user, file));

        await().atMost(WAIT)
                .untilAsserted(() -> assertThat(
                                similarityService.find(user, file, user).status())
                        .isEqualTo(SimilarStatus.READY));
        // 색인을 먼저 쓰고 상태는 그 뒤에 커밋한다
        await().atMost(WAIT)
                .untilAsserted(() -> assertThat(jdbc.queryForObject(
                                "SELECT embedding_model FROM tb_document_index WHERE user_seq = ? AND resource_seq = ?",
                                String.class,
                                user,
                                file))
                        .isEqualTo("local-hash-bigram#2"));
        assertThat(countDocs(file)).isGreaterThan(1); // 청크는 그대로
    }

    @Test
    void 옛_방식으로_추출한_PDF_는_백필로_본문까지_다시_만든다() throws Exception {
        long file = commit(f -> f.file(user, null, "old.pdf"));
        attachContent(user, file, linedPdf("Total 548", "Zebrafish 685"));
        emit(OutboxEvent.contentChanged(user, file));
        awaitStatus(file, "INDEXED");
        // 도입 전 상태: 줄 끝 낱말이 붙어 있다
        commitSql(
                "UPDATE tb_document_chunk SET content = 'Total 548Zebrafish 685' WHERE user_seq = ? AND resource_seq = ?",
                user,
                file);
        commitSql("UPDATE tb_document_index SET text_format = 1 WHERE user_seq = ? AND resource_seq = ?", user, file);
        searchIndex.deleteResources(List.of(file));

        emit(OutboxEvent.contentChanged(user, file)); // 백필과 같은 이벤트

        await().atMost(WAIT)
                .untilAsserted(() -> assertThat(jdbc.queryForMap(
                                "SELECT status, text_format FROM tb_document_index WHERE user_seq = ? AND resource_seq = ?",
                                user,
                                file))
                        .containsEntry("status", "INDEXED")
                        .containsEntry("text_format", DocumentIndexState.TEXT_FORMAT));
        assertThat(jdbc.queryForObject(
                        "SELECT content FROM tb_document_chunk WHERE user_seq = ? AND resource_seq = ?",
                        String.class,
                        user,
                        file))
                .isEqualTo("Total 548" + ExtractedText.LINE_END + "Zebrafish 685");
        await().atMost(WAIT)
                .untilAsserted(() -> assertThat(allDocs(file))
                        .extracting(d -> d.path("content").asString(""))
                        .contains("Total 548 Zebrafish 685"));

        // 다시 추출하지 못한 파일은 본문·상태를 그대로 두고 판만 올린다
        commitSql("UPDATE tb_document_index SET text_format = 1 WHERE user_seq = ? AND resource_seq = ?", user, file);
        tx.executeWithoutResult(s -> documentRepository.keepText(user, file));
        assertThat(jdbc.queryForMap(
                        "SELECT status, chunk_count, text_format FROM tb_document_index WHERE user_seq = ? AND resource_seq = ?",
                        user,
                        file))
                .containsEntry("status", "INDEXED")
                .containsEntry("chunk_count", 1)
                .containsEntry("text_format", DocumentIndexState.TEXT_FORMAT);
    }

    private static byte[] linedPdf(String... lines) throws IOException {
        try (var doc = new PDDocument();
                var out = new ByteArrayOutputStream()) {
            var page = new PDPage();
            doc.addPage(page);
            try (var content = new PDPageContentStream(doc, page)) {
                content.beginText();
                content.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
                content.newLineAtOffset(72, 700);
                for (String line : lines) {
                    content.showText(line);
                    content.newLineAtOffset(0, -14);
                }
                content.endText();
            }
            doc.save(out);
            return out.toByteArray();
        }
    }

    @Test
    void 공유_폴더_안에서_보기가_막힌_파일은_본문으로_찾을_수_없다() {
        String word = "quartzveto";
        long folder = commit(f -> f.folder(other, null, "보기 공유"));
        long blocked = commit(f -> f.file(other, folder, "blocked.txt"));
        long open = commit(f -> f.file(other, folder, "open.txt"));
        commit(f -> f.shareWith(other, folder, user, StowbaseFixtures.Perm.VIEW));
        commit(f -> f.shareWith(
                other,
                blocked,
                user,
                new StowbaseFixtures.Perm(false, false, false, false, false, false))); // 더 가까운 공유가 보기를 막는다
        for (long file : new long[] {blocked, open}) {
            attachContent(other, file, "대외비 " + word + " 내용");
            emit(OutboxEvent.contentChanged(other, file));
            awaitStatus(other, file, "INDEXED");
        }

        var page = resourceUseCase.search(
                ResourceSearchCommand.builder()
                        .searchType(ResourceSearchType.ALL)
                        .searchKeyword(word)
                        .pageSize(50)
                        .build(),
                user);

        assertThat(page.list()).extracting(info -> info.resourceSeq()).containsExactly(open);
    }

    @Test
    void 제공자_없이_색인한_파일은_본문_검색만_되고_제공자를_넣은_뒤_백필하면_벡터가_생긴다() {
        long file = commit(f -> f.file(user, null, "no-provider.txt"));
        attachContent(file, "제공자없음확인 문서입니다.");
        emit(OutboxEvent.contentChanged(user, file));
        awaitStatus(file, "INDEXED");
        var withoutProvider = new DocumentIndexingService(
                sourceReader, tenantPolicy, documentRepository, new NoEmbedder(), searchIndex, tx, 64, metrics);

        assertThat(withoutProvider.index(user, file, null, true)).isTrue();

        assertThat(contentHits("제공자없음확인")).contains(String.valueOf(file));
        assertThat(allDocs(file))
                .allSatisfy(
                        doc -> assertThat(doc.path("embedding").isMissingNode()).isTrue());
        assertThat(similarityService.find(user, file, user).status()).isEqualTo(SimilarStatus.NOT_INDEXED);
        assertThat(withoutProvider.index(user, file, null, false)).isFalse(); // 제공자가 그대로면 다시 하지 않는다

        emit(OutboxEvent.contentChanged(user, file)); // 백필과 같은 이벤트

        await().atMost(WAIT)
                .untilAsserted(() -> assertThat(allDocs(file))
                        .allSatisfy(
                                doc -> assertThat(doc.path("embedding").size()).isEqualTo(64)));
    }

    @Test
    void 전체_검색은_이름_또는_본문이_맞은_파일을_하이라이트와_함께_준다() {
        String word = "zephyrquartz"; // 분석기(nori·cjk)와 무관하게 한 토큰
        long byName = commit(f -> f.file(user, null, word + ".txt"));
        long byContent = commit(f -> f.file(user, null, "notes.txt"));
        long sharedByContent = commit(f -> f.file(other, null, "shared-notes.txt"));
        long notShared = commit(f -> f.file(other, null, "other-notes.txt"));
        commit(f -> f.shareWith(other, sharedByContent, user, StowbaseFixtures.Perm.VIEW));
        attachContent(user, byContent, "남극 " + word + " 내용과 일정 <script>");
        attachContent(other, sharedByContent, "공유받은 " + word + " 자료");
        attachContent(other, notShared, "남의 " + word + " 자료");
        for (long[] f : new long[][] {{user, byContent}, {other, sharedByContent}, {other, notShared}}) {
            emit(OutboxEvent.contentChanged((int) f[0], f[1]));
        }
        awaitStatus(user, byContent, "INDEXED");
        awaitStatus(other, sharedByContent, "INDEXED");
        awaitStatus(other, notShared, "INDEXED");

        var page = resourceUseCase.search(
                ResourceSearchCommand.builder()
                        .searchType(ResourceSearchType.ALL)
                        .searchKeyword(word)
                        .pageSize(50)
                        .build(),
                user);

        Map<Long, String> highlights = new java.util.HashMap<>();
        page.list().forEach(info -> highlights.put(info.resourceSeq(), info.contentHighlight()));
        assertThat(highlights.keySet())
                .contains(byName, byContent, sharedByContent)
                .doesNotContain(notShared);
        assertThat(highlights.get(byName)).isNull(); // 이름으로만 맞음
        assertThat(highlights.get(byContent))
                .contains("<em>" + word + "</em>", "&lt;script&gt;"); // 본문은 이스케이프, 맞은 낱말만 <em>
        assertThat(highlights.get(sharedByContent)).contains("<em>" + word + "</em>");
    }

    @Test
    void 본문_검색은_낱말이_문서_안에_멀리_떨어져_있어도_찾는다() {
        String filler = "이 문단은 두 낱말 사이를 벌려 서로 다른 청크에 들어가게 합니다.\n\n".repeat(20);
        long near = commit(f -> f.file(user, null, "near.txt"));
        long far = commit(f -> f.file(user, null, "far.txt"));
        long far2 = commit(f -> f.file(user, null, "far2.txt"));
        long onlyOne = commit(f -> f.file(user, null, "only-one.txt"));
        long notShared = commit(f -> f.file(other, null, "far-other.txt"));
        attachContent(user, near, "obsidianlark 그리고 velvetcomet 내용");
        attachContent(user, far, "obsidianlark 시작\n\n" + filler + "velvetcomet 끝");
        attachContent(user, far2, "velvetcomet 시작\n\n" + filler + "obsidianlark 끝");
        attachContent(user, onlyOne, "obsidianlark 시작\n\n" + filler);
        attachContent(other, notShared, "obsidianlark 시작\n\n" + filler + "velvetcomet 끝");
        Map<Long, Integer> owners = Map.of(near, user, far, user, far2, user, onlyOne, user, notShared, other);
        owners.forEach((file, owner) -> emit(OutboxEvent.contentChanged(owner, file)));
        owners.forEach((file, owner) -> awaitStatus(owner, file, "INDEXED"));
        assertThat(countDocs(far)).as("파일 문서 1 + 청크 여러 개").isGreaterThan(2);
        var scope = new SearchScope(StowbaseFixtures.DEFAULT_TENANT, user, Set.of());

        var matches = searchIndex.matchFiles("obsidianlark velvetcomet", scope, 10);

        assertThat(matches).extracting(FileMatch::resourceSeq).containsExactlyInAnyOrder(near, far, far2);
        assertThat(matches.getFirst().resourceSeq()).isEqualTo(near); // 모인 파일이 먼저
        assertThat(searchIndex.matchFiles("obsidianlark velvetcomet", scope, 2)).hasSize(2); // 남은 자리만큼만 더한다
        assertThat(matches.getLast().highlight()).containsPattern("<em>(obsidianlark|velvetcomet)</em>");
        // 이미 채웠으면 흩어진 파일은 찾지 않는다
        assertThat(searchIndex.matchFiles("obsidianlark velvetcomet", scope, 1))
                .extracting(FileMatch::resourceSeq)
                .containsExactly(near);
        // 분석기가 버리는 낱말(기호)은 없는 셈 친다. 그런 낱말뿐이면 아무것도 찾지 않는다
        assertThat(searchIndex.matchFiles("obsidianlark & velvetcomet", scope, 10))
                .extracting(FileMatch::resourceSeq)
                .containsExactlyInAnyOrder(near, far, far2);
        assertThat(searchIndex.matchFiles("& !", scope, 10)).isEmpty();
        assertThat(searchIndex.matchFiles("obsidianlark 없는낱말qz", scope, 10)).isEmpty();
    }

    @Test
    @Transactional
    void 도메인_변경이_같은_트랜잭션에_outbox_이벤트를_남긴다() {
        long file = StowbaseFixtures.of(jdbc).file(user, null, "hook.txt");

        resourceService.updateIsDeleteByFile(file, user);
        resourceService.deleteResourceAndVersions(file, user);

        assertThat(jdbc.queryForList(
                        "SELECT event_type FROM tb_outbox_event WHERE aggregate_seq = ? ORDER BY outbox_seq",
                        String.class,
                        file))
                .containsExactly("TRASHED", "PURGED");
    }

    @Test
    void 색인_단계에서_멈춘_문서는_내용_이벤트로_다시_색인된다() {
        long file = commit(f -> f.file(user, null, "stuck.txt"));
        attachContent(file, "색인 단계가 DLQ 로 빠진 문서도 백필을 다시 돌리면 검색에 돌아와야 합니다.");
        emit(OutboxEvent.contentChanged(user, file));
        awaitStatus(file, "INDEXED");
        int attempt = jdbc.queryForObject(
                "SELECT attempt FROM tb_document_index WHERE user_seq = ? AND resource_seq = ?",
                Integer.class,
                user,
                file);

        // 색인 재시도가 소진돼 DLQ 로 간 상태 — PG 는 EXTRACTED, 색인에는 없다
        searchIndex.deleteResources(List.of(file));
        commitSql(
                "UPDATE tb_document_index SET status = 'EXTRACTED' WHERE user_seq = ? AND resource_seq = ?",
                user,
                file);
        await().atMost(WAIT).untilAsserted(() -> assertThat(countDocs(file)).isZero());

        // 백필과 같은 내용 이벤트 — 다시 추출하지 않고 색인만 다시 한다
        emit(OutboxEvent.contentChanged(user, file));
        awaitStatus(file, "INDEXED");
        await().atMost(WAIT).untilAsserted(() -> assertThat(countDocs(file)).isPositive());
        assertThat(jdbc.queryForObject(
                        "SELECT attempt FROM tb_document_index WHERE user_seq = ? AND resource_seq = ?",
                        Integer.class,
                        user,
                        file))
                .isEqualTo(attempt);
    }

    // ---------------------------------------------------------------- helpers

    private long commit(ToLongFunction<StowbaseFixtures> fixture) {
        return tx.execute(s -> fixture.applyAsLong(StowbaseFixtures.of(jdbc)));
    }

    private void commitSql(String sql, Object... args) {
        tx.executeWithoutResult(s -> jdbc.update(sql, args));
    }

    private void emit(OutboxEvent event) {
        tx.executeWithoutResult(s -> outboxAppender.append(event));
    }

    /** 내용 객체를 올리고 resource_save_name 을 그 키로 — 업로드 완료와 같은 상태 */
    private void attachContent(long resourceSeq, String text) {
        attachContent(user, resourceSeq, text);
    }

    private void attachContent(int owner, long resourceSeq, String text) {
        attachContent(owner, resourceSeq, text.getBytes(StandardCharsets.UTF_8));
    }

    private void attachContent(int owner, long resourceSeq, byte[] bytes) {
        String key = "docai-it/" + UUID.randomUUID();
        storageService.upload(new FileData("text/plain", new ByteArrayInputStream(bytes), bytes.length), key);
        storageKeys.add(key);
        commitSql(
                "UPDATE tb_resource SET resource_save_name = ?, size_byte = ? WHERE user_seq = ? AND resource_seq = ?",
                key,
                bytes.length,
                owner,
                resourceSeq);
    }

    private void awaitStatus(long resourceSeq, String status) {
        awaitStatus(user, resourceSeq, status);
    }

    private void awaitStatus(int owner, long resourceSeq, String status) {
        await().atMost(WAIT)
                .untilAsserted(() -> assertThat(jdbc.queryForList(
                                "SELECT status FROM tb_document_index WHERE user_seq = ? AND resource_seq = ?",
                                String.class,
                                owner,
                                resourceSeq))
                        .containsExactly(status));
    }

    private int ocrTurns(int owner) {
        return jdbc.queryForObject("SELECT count(*) FROM tb_ocr_turn WHERE user_seq = ?", Integer.class, owner);
    }

    private List<String> piiScan(long resourceSeq) {
        return jdbc.queryForList(
                "SELECT level FROM tb_pii_scan WHERE user_seq = ? AND resource_seq = ?",
                String.class,
                piiUser,
                resourceSeq);
    }

    private void awaitOutboxDrained() {
        await().atMost(WAIT)
                .until(() -> jdbc.queryForObject(
                                "SELECT count(*) FROM tb_outbox_event WHERE published_date IS NULL", Long.class)
                        == 0);
        // 발행 뒤 컨슈머가 처리할 시간 — 중복 이벤트가 "아무 일도 하지 않음" 을 보려면 처리 완료 신호가 없으므로 잠깐 기다린다
        await().pollDelay(Duration.ofSeconds(2)).until(() -> true);
    }

    private OpenSearchIndex index() {
        return (OpenSearchIndex) searchIndex;
    }

    private List<JsonNode> allDocs(long resourceSeq) {
        JsonNode result = index().search(Map.of(
                "size", 100, "query", Map.of("term", Map.of("resource_seq", String.valueOf(resourceSeq)))));
        List<JsonNode> docs = new ArrayList<>();
        result.path("hits").path("hits").forEach(hit -> docs.add(hit.path("_source")));
        return docs;
    }

    private long countDocs(long resourceSeq) {
        return allDocs(resourceSeq).size();
    }

    private JsonNode fileDoc(long resourceSeq) {
        return allDocs(resourceSeq).stream()
                .filter(d -> "FILE".equals(d.path("doc_type").asString()))
                .findFirst()
                .orElseThrow();
    }

    private List<String> contentHits(String word) {
        JsonNode result = index().search(Map.of("query", Map.of("match", Map.of("content", word))));
        List<String> seqs = new ArrayList<>();
        result.path("hits")
                .path("hits")
                .forEach(
                        hit -> seqs.add(hit.path("_source").path("resource_seq").asString()));
        return seqs;
    }

    private static List<String> strings(JsonNode array) {
        List<String> values = new ArrayList<>();
        array.forEach(v -> values.add(v.asString()));
        return values;
    }
}
