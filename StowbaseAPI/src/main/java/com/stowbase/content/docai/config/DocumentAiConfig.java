package com.stowbase.content.docai.config;

import com.stowbase.common.outbox.service.OutboxAppender;
import com.stowbase.content.docai.compare.VersionCompareService;
import com.stowbase.content.docai.compare.WorkbookReader;
import com.stowbase.content.docai.extract.BoundedParser;
import com.stowbase.content.docai.extract.Chunker;
import com.stowbase.content.docai.extract.DocumentExtractionService;
import com.stowbase.content.docai.extract.TikaTextExtractor;
import com.stowbase.content.docai.index.DocumentIndexingService;
import com.stowbase.content.docai.index.Embedder;
import com.stowbase.content.docai.index.HashingEmbedder;
import com.stowbase.content.docai.index.NoEmbedder;
import com.stowbase.content.docai.index.OpenSearchIndex;
import com.stowbase.content.docai.index.SearchIndex;
import com.stowbase.content.docai.index.SpringAiEmbedder;
import com.stowbase.content.docai.label.DocumentLabelLookup;
import com.stowbase.content.docai.metadata.DocumentMetadataService;
import com.stowbase.content.docai.metrics.DocumentAiMetrics;
import com.stowbase.content.docai.ocr.OcrQueue;
import com.stowbase.content.docai.ocr.OcrTextExtractor;
import com.stowbase.content.docai.ocr.OcrWorker;
import com.stowbase.content.docai.qa.DocumentAccessGuard;
import com.stowbase.content.docai.qa.ResourcePermissionAccessGuard;
import com.stowbase.content.docai.repository.DocumentRepository;
import com.stowbase.content.docai.search.DocumentContentSearchService;
import com.stowbase.content.docai.source.DocumentSourceReader;
import com.stowbase.content.docai.source.LiveFileFinder;
import com.stowbase.content.docai.tenant.DocumentAiTenantPolicy;
import com.stowbase.drive.application.file.properties.FileContentProperty;
import com.stowbase.drive.delivery.DeliveryGuard;
import com.stowbase.drive.permission.service.ResourcePermissionFindService;
import com.stowbase.drive.resource.version.service.ResourceVersionFindService;
import com.stowbase.drive.storage.service.StorageService;
import io.micrometer.core.instrument.MeterRegistry;
import java.net.http.HttpClient;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.json.JsonMapper;

/**
 * 문서 파이프라인 빈 — 본문 추출·색인·키워드 검색. 포트(TextExtractor·Embedder·SearchIndex) 구현을 여기서 고른다.
 * LLM 이 필요한 기능(요약·유사 문서·Q&A·어시스턴트)은 {@link DocumentLlmConfig}.
 * 컨슈머(DocumentEventListener)와 OCR 워커(OcrWorker)는 워커 토글이 켜진 프로세스에만 — 같은 이미지로 워커 Deployment 를 따로 띄울 때 WAS 는 끈다.
 */
@Slf4j
@Configuration(proxyBeanMethods = false)
public class DocumentAiConfig {

    @Bean
    DocumentAiMetrics documentAiMetrics(MeterRegistry meterRegistry) {
        return new DocumentAiMetrics(meterRegistry);
    }

    @Bean(destroyMethod = "close")
    TikaTextExtractor textExtractor(DocumentAiProperty property, FileContentProperty fileContentProperty) {
        return new TikaTextExtractor(property.extract(), fileContentProperty);
    }

    @Bean
    OcrTextExtractor ocrTextExtractor(DocumentAiProperty property) {
        return new OcrTextExtractor(property.ocr(), property.extract().writeLimit());
    }

    @Bean
    Embedder embedder(
            DocumentAiProperty property, ObjectProvider<EmbeddingModel> embeddingModel, DocumentAiMetrics metrics) {
        var embedding = property.embedding();
        if (embedding.isHash()) {
            return new HashingEmbedder(embedding, metrics);
        }
        if (!embedding.isConfigured()) {
            log.info("[DocumentAi] no AI provider (STOWBASE_DOCUMENT_AI_PROVIDER) — keyword search only. "
                    + "After setting one, run the backfill to index vectors");
            return new NoEmbedder();
        }
        var model = embedding.isOpenAi() ? embeddingModel.getIfAvailable() : null;
        if (model == null) {
            throw new IllegalStateException(
                    "unusable embedding provider: set STOWBASE_DOCUMENT_AI_PROVIDER=openai (with OPENAI_API_KEY) "
                            + "or hash (local, no external calls), or none. current: " + embedding.provider());
        }
        return new SpringAiEmbedder(model, embedding, metrics);
    }

    @Bean
    SearchIndex searchIndex(DocumentAiProperty property, JsonMapper jsonMapper) {
        var index = property.index();
        var http =
                HttpClient.newBuilder().connectTimeout(index.connectTimeout()).build();
        var requestFactory = new JdkClientHttpRequestFactory(http);
        requestFactory.setReadTimeout(index.readTimeout());
        var builder = RestClient.builder().baseUrl(index.url()).requestFactory(requestFactory);
        if (StringUtils.hasText(index.username())) {
            builder.defaultHeaders(
                    h -> h.setBasicAuth(index.username(), index.password() == null ? "" : index.password()));
        }
        builder.defaultHeader(HttpHeaders.ACCEPT, "application/json");
        return new OpenSearchIndex(
                builder.build(), jsonMapper, index, property.embedding().dimensions());
    }

    @Bean
    DocumentExtractionService documentExtractionService(
            DocumentSourceReader sourceReader,
            DocumentRepository documentRepository,
            DocumentAiTenantPolicy tenantPolicy,
            StorageService storageService,
            TikaTextExtractor textExtractor,
            OcrTextExtractor ocr,
            OutboxAppender outboxAppender,
            TransactionTemplate tx,
            DocumentAiProperty property,
            DocumentAiMetrics metrics) {
        return new DocumentExtractionService(
                sourceReader,
                documentRepository,
                tenantPolicy,
                storageService,
                textExtractor,
                ocr,
                Chunker.of(property.chunk()),
                outboxAppender,
                tx,
                property.extract(),
                metrics);
    }

    @Bean
    DocumentIndexingService documentIndexingService(
            DocumentSourceReader sourceReader,
            DocumentAiTenantPolicy tenantPolicy,
            DocumentRepository documentRepository,
            Embedder embedder,
            SearchIndex searchIndex,
            TransactionTemplate tx,
            DocumentAiProperty property,
            DocumentAiMetrics metrics) {
        return new DocumentIndexingService(
                sourceReader,
                tenantPolicy,
                documentRepository,
                embedder,
                searchIndex,
                tx,
                property.embedding().batchSize(),
                metrics);
    }

    @Bean
    DocumentMetadataService documentMetadataService(
            DocumentSourceReader sourceReader,
            DocumentRepository documentRepository,
            SearchIndex searchIndex,
            OutboxAppender outboxAppender,
            TransactionTemplate tx,
            DocumentAiMetrics metrics,
            DocumentLabelLookup labelLookup) {
        return new DocumentMetadataService(
                sourceReader, documentRepository, searchIndex, outboxAppender, tx, metrics, labelLookup);
    }

    @Bean
    LiveFileFinder liveFileFinder(DocumentSourceReader sourceReader, DocumentAiTenantPolicy tenantPolicy) {
        return new LiveFileFinder(sourceReader, tenantPolicy);
    }

    /** 버전 비교가 원본을 푸는 자리 — 사용자가 같은 파일로 되풀이해 부를 수 있어 스레드 수를 묶는다 */
    @Bean
    BoundedParser compareParser(DocumentAiProperty property) {
        return BoundedParser.fixedThreads(
                "compare-parse-",
                property.compare().concurrency(),
                property.extract().timeout());
    }

    @Bean
    VersionCompareService versionCompareService(
            DocumentSourceReader sourceReader,
            ResourceVersionFindService versionFindService,
            DeliveryGuard deliveryGuard,
            StorageService storageService,
            FileContentProperty fileContentProperty,
            BoundedParser compareParser,
            DocumentAiProperty property) {
        return new VersionCompareService(
                sourceReader,
                versionFindService,
                deliveryGuard,
                storageService,
                TikaTextExtractor.forCompare(property.extract(), fileContentProperty, compareParser),
                new WorkbookReader(compareParser, property.extract().writeLimit()),
                property.extract(),
                property.compare());
    }

    @Bean
    DocumentAccessGuard documentAccessGuard(ResourcePermissionFindService permissionFindService) {
        return new ResourcePermissionAccessGuard(permissionFindService);
    }

    @Bean
    DocumentContentSearchService documentContentSearchService(
            DocumentRepository documentRepository,
            SearchIndex searchIndex,
            DocumentAccessGuard accessGuard,
            DocumentAiTenantPolicy tenantPolicy,
            DocumentAiProperty property) {
        return new DocumentContentSearchService(
                documentRepository, searchIndex, accessGuard, tenantPolicy, property.search());
    }

    @Bean
    @ConditionalOnProperty(name = "stowbase.document.worker.enabled", havingValue = "true", matchIfMissing = true)
    DocumentEventListener documentEventListener(
            JsonMapper jsonMapper,
            DocumentExtractionService extractionService,
            DocumentIndexingService indexingService,
            DocumentMetadataService metadataService) {
        return new DocumentEventListener(jsonMapper, extractionService, indexingService, metadataService);
    }

    @Bean
    @ConditionalOnProperty(name = "stowbase.document.worker.enabled", havingValue = "true", matchIfMissing = true)
    OcrWorker ocrWorker(
            OcrQueue queue,
            DocumentExtractionService extractionService,
            OcrTextExtractor engine,
            TransactionTemplate tx,
            DocumentAiProperty property) {
        return new OcrWorker(queue, extractionService, engine, tx, property.ocr());
    }
}
