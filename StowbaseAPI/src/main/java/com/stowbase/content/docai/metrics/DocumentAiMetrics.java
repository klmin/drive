package com.stowbase.content.docai.metrics;

import com.stowbase.content.docai.model.DocumentIndexStatus;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.MultiGauge;
import io.micrometer.core.instrument.Tags;
import io.micrometer.core.instrument.Timer;
import java.time.Duration;
import java.util.Locale;
import java.util.Map;

/**
 * 문서 AI 지표(설계 §8) — 이름은 stowbase.docai.*. Kafka 컨슈머 랙은 Spring Kafka 의 클라이언트 지표(kafka.consumer.fetch.manager.records.lag*)가 따로 낸다.
 * <ul>
 *   <li>stowbase.docai.extract{ext, outcome} — 추출 시간(형식별)</li>
 *   <li>stowbase.docai.embed — 임베딩 호출 시간, stowbase.docai.embed.texts·tokens·errors{status}</li>
 *   <li>stowbase.docai.index.bulk — 색인 bulk 시간</li>
 *   <li>stowbase.docai.metadata{event} — 메타 이벤트 반영 시간</li>
 *   <li>stowbase.docai.e2e — 내용 변경 이벤트 발생 → 검색 가능(INDEXED)까지</li>
 *   <li>stowbase.docai.documents{status} — 상태별 건수(주기 갱신)</li>
 *   <li>stowbase.docai.llm.calls·tokens{type, direction}·errors{status} — 요약·Q&A 호출</li>
 * </ul>
 */
public class DocumentAiMetrics {

    private final MeterRegistry registry;
    private final MultiGauge documents;

    public DocumentAiMetrics(MeterRegistry registry) {
        this.registry = registry;
        this.documents = MultiGauge.builder("stowbase.docai.documents")
                .description("문서 AI 상태별 파일 수")
                .register(registry);
    }

    public void extracted(String ext, String outcome, Duration elapsed) {
        Timer.builder("stowbase.docai.extract")
                .description("본문 추출 시간")
                .tags("ext", ext == null ? "none" : ext.toLowerCase(Locale.ROOT), "outcome", outcome)
                .publishPercentileHistogram()
                .register(registry)
                .record(elapsed);
    }

    public void embedded(Duration elapsed) {
        Timer.builder("stowbase.docai.embed")
                .description("임베딩 시간(파일 단위)")
                .publishPercentileHistogram()
                .register(registry)
                .record(elapsed);
    }

    public void embeddingCalled(int texts, long tokens) {
        Counter.builder("stowbase.docai.embed.calls").register(registry).increment();
        Counter.builder("stowbase.docai.embed.texts").register(registry).increment(texts);
        Counter.builder("stowbase.docai.embed.tokens").register(registry).increment(tokens);
    }

    public void embeddingFailed(Throwable e) {
        Counter.builder("stowbase.docai.embed.errors")
                .tag("status", statusOf(e))
                .register(registry)
                .increment();
    }

    public void bulkIndexed(Duration elapsed) {
        Timer.builder("stowbase.docai.index.bulk")
                .description("OpenSearch bulk 시간")
                .publishPercentileHistogram()
                .register(registry)
                .record(elapsed);
    }

    public void metadataApplied(String event, Duration elapsed) {
        Timer.builder("stowbase.docai.metadata")
                .tag("event", event)
                .publishPercentileHistogram()
                .register(registry)
                .record(elapsed);
    }

    public void searchable(Duration sinceEvent) {
        Timer.builder("stowbase.docai.e2e")
                .description("내용 변경 → 검색 가능")
                .publishPercentileHistogram()
                .register(registry)
                .record(sinceEvent);
    }

    public void llmCalled(String type, long inputTokens, long outputTokens) {
        Counter.builder("stowbase.docai.llm.calls")
                .tag("type", type)
                .register(registry)
                .increment();
        Counter.builder("stowbase.docai.llm.tokens")
                .tags("type", type, "direction", "input")
                .register(registry)
                .increment(inputTokens);
        Counter.builder("stowbase.docai.llm.tokens")
                .tags("type", type, "direction", "output")
                .register(registry)
                .increment(outputTokens);
    }

    /** AI 어시스턴트 라우터가 고른 길(searchFiles·askDocuments·none) — 찾기/묻기 비율, 도구 미선택 */
    public void assistantRouted(String route) {
        Counter.builder("stowbase.docai.assistant.route")
                .tag("route", route)
                .register(registry)
                .increment();
    }

    public void llmFailed(String type, Throwable e) {
        Counter.builder("stowbase.docai.llm.errors")
                .tags("type", type, "status", statusOf(e))
                .register(registry)
                .increment();
    }

    public void documentCounts(Map<DocumentIndexStatus, Long> counts) {
        documents.register(
                counts.entrySet().stream()
                        .map(e -> MultiGauge.Row.of(Tags.of("status", e.getKey().name()), e.getValue()))
                        .toList(),
                true);
    }

    /** 429(요청 한도)를 따로 센다 — 판단표의 "임베딩 429" */
    static String statusOf(Throwable e) {
        for (Throwable c = e; c != null; c = c.getCause()) {
            String text = c.getClass().getSimpleName() + " " + c.getMessage();
            if (text.contains("429") || text.toLowerCase(Locale.ROOT).contains("rate limit")) {
                return "429";
            }
        }
        return "error";
    }
}
