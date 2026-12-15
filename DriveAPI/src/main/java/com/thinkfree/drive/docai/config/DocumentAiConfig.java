package com.thinkfree.drive.docai.config;

import com.thinkfree.drive.application.file.properties.FileContentProperty;
import com.thinkfree.drive.docai.assistant.AssistantConversationRepository;
import com.thinkfree.drive.docai.assistant.AssistantService;
import com.thinkfree.drive.docai.assistant.route.AssistantRouter;
import com.thinkfree.drive.docai.assistant.route.ChatModelAssistantRouter;
import com.thinkfree.drive.docai.assistant.search.AssistantUserDirectory;
import com.thinkfree.drive.docai.assistant.search.CriteriaResolver;
import com.thinkfree.drive.docai.assistant.search.FileSearchPort;
import com.thinkfree.drive.docai.extract.Chunker;
import com.thinkfree.drive.docai.extract.DocumentExtractionService;
import com.thinkfree.drive.docai.extract.TextExtractor;
import com.thinkfree.drive.docai.extract.TikaTextExtractor;
import com.thinkfree.drive.docai.index.DocumentIndexingService;
import com.thinkfree.drive.docai.index.Embedder;
import com.thinkfree.drive.docai.index.HashingEmbedder;
import com.thinkfree.drive.docai.index.OpenSearchIndex;
import com.thinkfree.drive.docai.index.SearchIndex;
import com.thinkfree.drive.docai.index.SpringAiEmbedder;
import com.thinkfree.drive.docai.metadata.DocumentMetadataService;
import com.thinkfree.drive.docai.metrics.DocumentAiMetrics;
import com.thinkfree.drive.docai.qa.ChatModelAnswerer;
import com.thinkfree.drive.docai.qa.ChatModelQuestionCondenser;
import com.thinkfree.drive.docai.qa.DocumentAccessGuard;
import com.thinkfree.drive.docai.qa.DocumentAnswerer;
import com.thinkfree.drive.docai.qa.DocumentQaService;
import com.thinkfree.drive.docai.qa.ExtractiveAnswerer;
import com.thinkfree.drive.docai.qa.QuestionCondenser;
import com.thinkfree.drive.docai.qa.ResourcePermissionAccessGuard;
import com.thinkfree.drive.docai.repository.DocumentRepository;
import com.thinkfree.drive.docai.search.DocumentContentSearchService;
import com.thinkfree.drive.docai.similar.DocumentSimilarityService;
import com.thinkfree.drive.docai.source.DocumentSourceReader;
import com.thinkfree.drive.docai.source.LiveFileFinder;
import com.thinkfree.drive.docai.summary.ChatModelSummarizer;
import com.thinkfree.drive.docai.summary.DocumentSummarizer;
import com.thinkfree.drive.docai.summary.DocumentSummaryService;
import com.thinkfree.drive.docai.summary.ExtractiveSummarizer;
import com.thinkfree.drive.docai.tenant.DocumentAiTenantPolicy;
import com.thinkfree.drive.outbox.service.OutboxAppender;
import com.thinkfree.drive.permission.service.ResourcePermissionFindService;
import com.thinkfree.drive.storage.service.StorageService;
import io.micrometer.core.instrument.MeterRegistry;
import java.net.http.HttpClient;
import java.time.Clock;
import org.springframework.ai.chat.model.ChatModel;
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
 * 문서 AI 빈 — drive.document.enabled=true 일 때만. 포트(TextExtractor·Embedder·SearchIndex) 구현을 여기서 고른다.
 * 컨슈머(DocumentEventListener)는 워커 토글이 켜진 프로세스에만 — 같은 이미지로 워커 Deployment 를 따로 띄울 때 WAS 는 끈다.
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "drive.document.enabled", havingValue = "true")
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
    Embedder embedder(
            DocumentAiProperty property, ObjectProvider<EmbeddingModel> embeddingModel, DocumentAiMetrics metrics) {
        var embedding = property.embedding();
        if (embedding.isHash()) {
            return new HashingEmbedder(embedding, metrics);
        }
        var model = embedding.isOpenAi() ? embeddingModel.getIfAvailable() : null;
        if (model == null) {
            throw new IllegalStateException(
                    "document AI needs an embedding provider: set DRIVE_DOCUMENT_AI_PROVIDER=openai (with OPENAI_API_KEY) "
                            + "or hash (local, no external calls). current: " + embedding.provider());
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
            TextExtractor textExtractor,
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
            DocumentAiMetrics metrics) {
        return new DocumentMetadataService(sourceReader, documentRepository, searchIndex, outboxAppender, tx, metrics);
    }

    /** 제공자가 hash 면 외부 호출 없는 발췌 요약(측정·개발용), openai 면 Spring AI ChatModel */
    @Bean
    DocumentSummarizer documentSummarizer(
            DocumentAiProperty property, ObjectProvider<ChatModel> chatModel, DocumentAiMetrics metrics) {
        if (property.embedding().isHash()) {
            return new ExtractiveSummarizer();
        }
        var model = chatModel.getIfAvailable();
        if (model == null) {
            throw new IllegalStateException(
                    "document AI summary needs a chat model: set DRIVE_DOCUMENT_AI_PROVIDER=openai (with OPENAI_API_KEY)");
        }
        return new ChatModelSummarizer(model, property.summary(), metrics);
    }

    @Bean
    LiveFileFinder liveFileFinder(DocumentSourceReader sourceReader, DocumentAiTenantPolicy tenantPolicy) {
        return new LiveFileFinder(sourceReader, tenantPolicy);
    }

    @Bean
    DocumentAccessGuard documentAccessGuard(ResourcePermissionFindService permissionFindService) {
        return new ResourcePermissionAccessGuard(permissionFindService);
    }

    @Bean
    DocumentSummaryService documentSummaryService(
            DocumentSourceReader sourceReader,
            LiveFileFinder liveFileFinder,
            DocumentRepository documentRepository,
            DocumentExtractionService extractionService,
            DocumentSummarizer summarizer,
            TransactionTemplate tx) {
        return new DocumentSummaryService(
                sourceReader, liveFileFinder, documentRepository, extractionService, summarizer, tx);
    }

    @Bean
    DocumentSimilarityService documentSimilarityService(
            LiveFileFinder liveFileFinder,
            DocumentRepository documentRepository,
            SearchIndex searchIndex,
            DocumentAccessGuard accessGuard,
            DocumentAiProperty property) {
        return new DocumentSimilarityService(
                liveFileFinder, documentRepository, searchIndex, accessGuard, property.similar());
    }

    /** 요약기와 같은 규칙 — hash 면 근거 인용만(외부 호출 없음), openai 면 ChatModel */
    @Bean
    DocumentAnswerer documentAnswerer(
            DocumentAiProperty property, ObjectProvider<ChatModel> chatModel, DocumentAiMetrics metrics) {
        if (property.embedding().isHash()) {
            return new ExtractiveAnswerer();
        }
        var model = chatModel.getIfAvailable();
        if (model == null) {
            throw new IllegalStateException(
                    "document AI Q&A needs a chat model: set DRIVE_DOCUMENT_AI_PROVIDER=openai (with OPENAI_API_KEY)");
        }
        return new ChatModelAnswerer(model, property.qa(), metrics);
    }

    /** 답변기와 같은 규칙 — hash 면 재작성하지 않는다(외부 호출 없음) */
    @Bean
    QuestionCondenser questionCondenser(
            DocumentAiProperty property, ObjectProvider<ChatModel> chatModel, DocumentAiMetrics metrics) {
        if (property.embedding().isHash()) {
            return QuestionCondenser.NONE;
        }
        var model = chatModel.getIfAvailable();
        if (model == null) {
            throw new IllegalStateException(
                    "document AI Q&A needs a chat model: set DRIVE_DOCUMENT_AI_PROVIDER=openai (with OPENAI_API_KEY)");
        }
        return new ChatModelQuestionCondenser(model, property.qa(), metrics);
    }

    @Bean
    DocumentQaService documentQaService(
            DocumentRepository documentRepository,
            Embedder embedder,
            SearchIndex searchIndex,
            DocumentAccessGuard accessGuard,
            QuestionCondenser condenser,
            DocumentAnswerer answerer,
            DocumentAiTenantPolicy tenantPolicy,
            DocumentAiProperty property) {
        return new DocumentQaService(
                documentRepository,
                embedder,
                searchIndex,
                accessGuard,
                condenser,
                answerer,
                tenantPolicy,
                property.qa());
    }

    /** 답변기와 같은 규칙 — hash 면 항상 묻기(외부 호출 없음), openai 면 tool calling 라우터 */
    @Bean
    AssistantRouter assistantRouter(
            DocumentAiProperty property,
            ObjectProvider<ChatModel> chatModel,
            JsonMapper jsonMapper,
            DocumentAiMetrics metrics) {
        if (property.embedding().isHash()) {
            return AssistantRouter.NONE;
        }
        var model = chatModel.getIfAvailable();
        if (model == null) {
            throw new IllegalStateException(
                    "document AI assistant needs a chat model: set DRIVE_DOCUMENT_AI_PROVIDER=openai (with OPENAI_API_KEY)");
        }
        var search = property.assistant().search();
        return new ChatModelAssistantRouter(
                model,
                search.routerModel(),
                search.routerReasoningEffort(),
                search.routerMaxOutputTokens(),
                property.qa().maxQuestionLength(),
                jsonMapper,
                metrics,
                Clock.systemUTC());
    }

    @Bean
    AssistantService assistantService(
            DocumentQaService qaService,
            DocumentAccessGuard accessGuard,
            AssistantConversationRepository conversationRepository,
            AssistantRouter router,
            AssistantUserDirectory userDirectory,
            FileSearchPort fileSearch,
            TransactionTemplate tx,
            DocumentAiProperty property) {
        var criteriaResolver = new CriteriaResolver(
                userDirectory, property.assistant().search().maxOwners(), Clock.systemUTC());
        return new AssistantService(
                qaService,
                accessGuard,
                conversationRepository,
                router,
                criteriaResolver,
                fileSearch,
                tx,
                property,
                Clock.systemUTC());
    }

    @Bean
    DocumentContentSearchService documentContentSearchService(
            DocumentRepository documentRepository,
            SearchIndex searchIndex,
            DocumentAiTenantPolicy tenantPolicy,
            DocumentAiProperty property) {
        return new DocumentContentSearchService(documentRepository, searchIndex, tenantPolicy, property.search());
    }

    @Bean
    @ConditionalOnProperty(name = "drive.document.worker.enabled", havingValue = "true", matchIfMissing = true)
    DocumentEventListener documentEventListener(
            JsonMapper jsonMapper,
            DocumentExtractionService extractionService,
            DocumentIndexingService indexingService,
            DocumentMetadataService metadataService) {
        return new DocumentEventListener(jsonMapper, extractionService, indexingService, metadataService);
    }
}
