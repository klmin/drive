package com.thinkfree.drive.docai.config;

import com.thinkfree.drive.docai.assistant.AssistantConversationRepository;
import com.thinkfree.drive.docai.assistant.AssistantService;
import com.thinkfree.drive.docai.assistant.route.AssistantRouter;
import com.thinkfree.drive.docai.assistant.route.ChatModelAssistantRouter;
import com.thinkfree.drive.docai.assistant.search.AssistantUserDirectory;
import com.thinkfree.drive.docai.assistant.search.CriteriaResolver;
import com.thinkfree.drive.docai.assistant.search.FileSearchPort;
import com.thinkfree.drive.docai.extract.DocumentExtractionService;
import com.thinkfree.drive.docai.index.Embedder;
import com.thinkfree.drive.docai.index.SearchIndex;
import com.thinkfree.drive.docai.label.ChatModelClassifier;
import com.thinkfree.drive.docai.label.DocumentClassifier;
import com.thinkfree.drive.docai.label.DocumentLabelListener;
import com.thinkfree.drive.docai.label.DocumentLabelRepository;
import com.thinkfree.drive.docai.label.DocumentLabelService;
import com.thinkfree.drive.docai.metrics.DocumentAiMetrics;
import com.thinkfree.drive.docai.qa.ChatModelAnswerer;
import com.thinkfree.drive.docai.qa.ChatModelQuestionCondenser;
import com.thinkfree.drive.docai.qa.DocumentAccessGuard;
import com.thinkfree.drive.docai.qa.DocumentAnswerer;
import com.thinkfree.drive.docai.qa.DocumentQaService;
import com.thinkfree.drive.docai.qa.ExtractiveAnswerer;
import com.thinkfree.drive.docai.qa.QuestionCondenser;
import com.thinkfree.drive.docai.repository.DocumentRepository;
import com.thinkfree.drive.docai.similar.DocumentSimilarityService;
import com.thinkfree.drive.docai.source.DocumentSourceReader;
import com.thinkfree.drive.docai.source.LiveFileFinder;
import com.thinkfree.drive.docai.summary.ChatModelSummarizer;
import com.thinkfree.drive.docai.summary.DocumentSummarizer;
import com.thinkfree.drive.docai.summary.DocumentSummaryService;
import com.thinkfree.drive.docai.summary.ExtractiveSummarizer;
import com.thinkfree.drive.docai.tenant.DocumentAiTenantPolicy;
import com.thinkfree.drive.malware.guard.MalwareGuard;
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
                    "document AI summary needs a chat model: set DRIVE_DOCUMENT_AI_PROVIDER=openai (with OPENAI_API_KEY)");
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
                    "document AI labels need a chat model: set DRIVE_DOCUMENT_AI_PROVIDER=openai (with OPENAI_API_KEY)");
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
    @ConditionalOnProperty(name = "drive.document.worker.enabled", havingValue = "true", matchIfMissing = true)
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
}
