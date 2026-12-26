package com.stowbase.content.docai.config;

import com.stowbase.content.docai.assistant.AssistantConversationRepository;
import com.stowbase.content.docai.assistant.AssistantService;
import com.stowbase.content.docai.assistant.route.AssistantRouter;
import com.stowbase.content.docai.assistant.route.ChatModelAssistantRouter;
import com.stowbase.content.docai.assistant.search.AssistantUserDirectory;
import com.stowbase.content.docai.assistant.search.CriteriaResolver;
import com.stowbase.content.docai.assistant.search.FileSearchPort;
import com.stowbase.content.docai.compare.ChangeSummarizer;
import com.stowbase.content.docai.compare.ChatModelChangeSummarizer;
import com.stowbase.content.docai.compare.ExtractiveChangeSummarizer;
import com.stowbase.content.docai.compare.VersionCompareService;
import com.stowbase.content.docai.compare.VersionSummaryService;
import com.stowbase.content.docai.extract.DocumentExtractionService;
import com.stowbase.content.docai.index.Embedder;
import com.stowbase.content.docai.index.SearchIndex;
import com.stowbase.content.docai.label.ChatModelClassifier;
import com.stowbase.content.docai.label.DocumentClassifier;
import com.stowbase.content.docai.label.DocumentLabelListener;
import com.stowbase.content.docai.label.DocumentLabelRepository;
import com.stowbase.content.docai.label.DocumentLabelService;
import com.stowbase.content.docai.metrics.DocumentAiMetrics;
import com.stowbase.content.docai.qa.ChatModelAnswerer;
import com.stowbase.content.docai.qa.ChatModelQuestionCondenser;
import com.stowbase.content.docai.qa.DocumentAccessGuard;
import com.stowbase.content.docai.qa.DocumentAnswerer;
import com.stowbase.content.docai.qa.DocumentQaService;
import com.stowbase.content.docai.qa.ExtractiveAnswerer;
import com.stowbase.content.docai.qa.QuestionCondenser;
import com.stowbase.content.docai.repository.DocumentRepository;
import com.stowbase.content.docai.similar.DocumentSimilarityService;
import com.stowbase.content.docai.source.DocumentSourceReader;
import com.stowbase.content.docai.source.LiveFileFinder;
import com.stowbase.content.docai.summary.ChatModelSummarizer;
import com.stowbase.content.docai.summary.DocumentSummarizer;
import com.stowbase.content.docai.summary.DocumentSummaryService;
import com.stowbase.content.docai.summary.ExtractiveSummarizer;
import com.stowbase.content.docai.tenant.DocumentAiTenantPolicy;
import com.stowbase.content.malware.guard.MalwareGuard;
import java.time.Clock;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

/** 임베딩·LLM 이 있어야 하는 기능의 빈 — 제공자를 넣지 않은 서버에는 없고, API 는 503 으로 답한다 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnDocumentLlm
public class DocumentLlmConfig {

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
                    "document AI summary needs a chat model: set STOWBASE_DOCUMENT_AI_PROVIDER=openai (with OPENAI_API_KEY)");
        }
        return new ChatModelSummarizer(model, property.summary(), metrics);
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

    /** 요약기와 같은 규칙 — hash 면 바뀐 글을 그대로 보여 준다(외부 호출 없음), openai 면 ChatModel */
    @Bean
    ChangeSummarizer changeSummarizer(
            DocumentAiProperty property, ObjectProvider<ChatModel> chatModel, DocumentAiMetrics metrics) {
        if (property.embedding().isHash()) {
            return new ExtractiveChangeSummarizer();
        }
        var model = chatModel.getIfAvailable();
        if (model == null) {
            throw new IllegalStateException(
                    "document AI version summary needs a chat model: set STOWBASE_DOCUMENT_AI_PROVIDER=openai (with OPENAI_API_KEY)");
        }
        return new ChatModelChangeSummarizer(model, property.summary(), metrics);
    }

    @Bean
    VersionSummaryService versionSummaryService(
            LiveFileFinder liveFileFinder, VersionCompareService compareService, ChangeSummarizer summarizer) {
        return new VersionSummaryService(liveFileFinder, compareService, summarizer);
    }

    /** 요약기와 같은 규칙 — hash 면 분류하지 않는다(외부 호출 없음), openai 면 ChatModel */
    @Bean
    DocumentClassifier documentClassifier(
            DocumentAiProperty property, ObjectProvider<ChatModel> chatModel, DocumentAiMetrics metrics) {
        if (property.embedding().isHash()) {
            return DocumentClassifier.NONE;
        }
        var model = chatModel.getIfAvailable();
        if (model == null) {
            throw new IllegalStateException(
                    "document AI labels need a chat model: set STOWBASE_DOCUMENT_AI_PROVIDER=openai (with OPENAI_API_KEY)");
        }
        return new ChatModelClassifier(model, property.label(), metrics);
    }

    @Bean
    DocumentLabelService documentLabelService(
            DocumentSourceReader sourceReader,
            DocumentAiTenantPolicy tenantPolicy,
            DocumentRepository documentRepository,
            DocumentLabelRepository labelRepository,
            MalwareGuard malwareGuard,
            DocumentClassifier classifier) {
        return new DocumentLabelService(
                sourceReader, tenantPolicy, documentRepository, labelRepository, malwareGuard, classifier);
    }

    @Bean
    @ConditionalOnProperty(name = "stowbase.document.worker.enabled", havingValue = "true", matchIfMissing = true)
    DocumentLabelListener documentLabelListener(JsonMapper jsonMapper, DocumentLabelService labelService) {
        return new DocumentLabelListener(jsonMapper, labelService);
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
                    "document AI Q&A needs a chat model: set STOWBASE_DOCUMENT_AI_PROVIDER=openai (with OPENAI_API_KEY)");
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
                    "document AI Q&A needs a chat model: set STOWBASE_DOCUMENT_AI_PROVIDER=openai (with OPENAI_API_KEY)");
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
                    "document AI assistant needs a chat model: set STOWBASE_DOCUMENT_AI_PROVIDER=openai (with OPENAI_API_KEY)");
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
}
