package com.thinkfree.drive.docai.assistant.route;

import static org.assertj.core.api.Assertions.assertThat;

import com.thinkfree.drive.common.search.enums.SortOrder;
import com.thinkfree.drive.docai.assistant.search.CriteriaResolver;
import com.thinkfree.drive.docai.assistant.search.Period;
import com.thinkfree.drive.docai.assistant.search.SearchFilesArgs;
import com.thinkfree.drive.docai.llm.LlmUsage;
import com.thinkfree.drive.docai.metrics.DocumentAiMetrics;
import com.thinkfree.drive.docai.qa.QaTurn;
import com.thinkfree.drive.resource.enums.ResourceSortField;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Function;
import java.util.stream.Stream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * 라우터 실제 모델 평가 — src/test/resources/assistant/route-eval.jsonl(docs/design/ai-assistant-nl-search.md §8 측정).
 * 키가 있는 환경에서 손으로 돌린다(CI 제외, 외부 호출·비용):
 * <pre>
 *   OPENAI_API_KEY=... ./gradlew assistantRouteEval [-Dllm.eval.models=gpt-4.1-mini,gpt-4.1-nano]
 * </pre>
 * 결과는 build/reports/llm-eval/assistant-route-{model}.md. 목표: 도구 선택 ≥ 95%, 조건 필드별 ≥ 90%, 기간 100%.
 * <p>
 * 채점: 기대값이 없으면 null 이어야 한다(지어내지 않기), 배열이면 그중 하나(null 포함 가능), "*" 는 보지 않는다.
 * 서버가 해석하는 값으로 본다: 인자는 {@link SearchFilesArgs#normalized()}, 기간은 날짜 범위({@link CriteriaResolver#dateRange})로
 * 비교한다(올해 = 1/1~오늘 RANGE 와 THIS_YEAR 는 같다). 수정일 내림차순 정렬은 기본값이라 빈 것과 같다. sortOrder 는 기대 정렬이 있을 때만 본다.
 * 묻기의 mustContain 은 라우터가 풀어 쓴 질문에 모두 들어 있어야 한다(이어 묻기 재작성).
 * <p>
 * 이어 묻기(C3): previous 는 직전 찾기 조건 — 모델이 refinePrevious 를 고르면 서버처럼({@link CriteriaResolver#refine}) 그 위에 덮어쓴 뒤 채점한다.
 * 그래서 이어 찾기를 놓치면(조건이 빠짐) 틀리고, 새 검색에 직전 조건을 끌고 와도 틀린다.
 * 묻기의 onPreviousResults 는 기대값이 있을 때만 본다.
 */
@Tag("llm-eval")
@EnabledIfSystemProperty(named = "llm.eval", matches = "true")
class AssistantRouteEvalTest {

    /** 평가 세트의 "오늘" — 11월 = 지난달, 작년 = 2025. KST 정오 */
    private static final Clock TODAY = Clock.fixed(Instant.parse("2026-12-16T03:00:00Z"), ZoneOffset.UTC);

    private static final LocalDate TODAY_DATE = LocalDate.of(2026, 12, 16);
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final double TOOL_TARGET = 0.95;
    private static final double FIELD_TARGET = 0.90;

    private static final Map<String, Function<SearchFilesArgs, Object>> FIELDS = fields();

    static Stream<String> models() {
        return Arrays.stream(
                        System.getProperty("llm.eval.models", "gpt-4.1-mini").split(","))
                .map(String::strip)
                .filter(m -> !m.isEmpty());
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("models")
    void route(String model) throws Exception {
        var router = new ChatModelAssistantRouter(
                chatModel(model),
                model,
                System.getProperty("llm.eval.reasoning-effort"),
                300,
                1000,
                JSON,
                new DocumentAiMetrics(new SimpleMeterRegistry()),
                TODAY);
        List<Case> cases = cases();

        List<Result> results;
        try (ExecutorService pool = Executors.newFixedThreadPool(4)) {
            var futures =
                    cases.stream().map(c -> pool.submit(() -> run(router, c))).toList();
            results = new ArrayList<>();
            for (var future : futures) {
                results.add(future.get());
            }
        }

        Report report = Report.of(results);
        Path file =
                Path.of("build/reports/llm-eval/assistant-route-" + model.replaceAll("[^A-Za-z0-9.-]", "_") + ".md");
        Files.createDirectories(file.getParent());
        Files.writeString(file, report.markdown(model));
        System.out.println(report.markdown(model));

        assertThat(report.toolAccuracy()).as("tool accuracy, see " + file).isGreaterThanOrEqualTo(TOOL_TARGET);
        report.fieldAccuracy()
                .forEach((field, accuracy) -> assertThat(accuracy)
                        .as(field + " accuracy, see " + file)
                        .isGreaterThanOrEqualTo("period".equals(field) ? 1.0 : FIELD_TARGET));
        assertThat(report.rewriteAccuracy())
                .as("follow-up rewrite accuracy, see " + file)
                .isGreaterThanOrEqualTo(FIELD_TARGET);
    }

    private static Result run(AssistantRouter router, Case c) {
        long start = System.nanoTime();
        Route route;
        try {
            route = router.route(c.question(), c.history());
        } catch (RuntimeException e) {
            return new Result(c, null, null, Map.of(), null, (System.nanoTime() - start) / 1_000_000, e.toString());
        }
        long millis = (System.nanoTime() - start) / 1_000_000;
        return switch (route) {
            case Route.Search search -> {
                SearchFilesArgs args = effective(c, search.args());
                yield new Result(c, ChatModelAssistantRouter.SEARCH_FILES, args, score(c, args), null, millis, null)
                        .withUsage(search.usage());
            }
            case Route.Ask ask ->
                new Result(
                                c,
                                ChatModelAssistantRouter.ASK_DOCUMENTS,
                                null,
                                previousResultsScore(c, ask),
                                rewriteOk(c, ask.question()),
                                millis,
                                null)
                        .withUsage(ask.usage())
                        .withQuestion(ask.question());
        };
    }

    /** 서버가 실제로 검색할 인자 — 이어 찾기면 직전 조건 위에 말한 것만 덮어쓴다(CriteriaResolver#refine 과 같은 규칙) */
    static SearchFilesArgs effective(Case c, SearchFilesArgs raw) {
        SearchFilesArgs said = raw.normalized();
        if (!said.refinePrevious() || c.previous() == null) {
            return said;
        }
        SearchFilesArgs base = c.previous().normalized();
        boolean period = said.period() != null;
        boolean sort = said.sortBy() != null;
        return new SearchFilesArgs(
                or(said.keyword(), base.keyword()),
                or(said.fileType(), base.fileType()),
                or(said.resourceType(), base.resourceType()),
                or(said.owner(), base.owner()),
                period ? said.period() : base.period(),
                period ? said.days() : base.days(),
                period ? said.from() : base.from(),
                period ? said.to() : base.to(),
                sort ? said.sortBy() : base.sortBy(),
                sort ? said.sortOrder() : or(said.sortOrder(), base.sortOrder()),
                true);
    }

    private static <T> T or(T value, T fallback) {
        return value != null ? value : fallback;
    }

    private static Map<String, Boolean> previousResultsScore(Case c, Route.Ask ask) {
        JsonNode expected = c.expect().get("onPreviousResults");
        return expected == null || !ChatModelAssistantRouter.ASK_DOCUMENTS.equals(c.tool())
                ? Map.of()
                : Map.of("onPreviousResults", expected.asBoolean() == ask.onPreviousResults());
    }

    /** 필드별 맞음/틀림 — 채점하지 않는 필드는 빠진다 */
    private static Map<String, Boolean> score(Case c, SearchFilesArgs args) {
        if (!ChatModelAssistantRouter.SEARCH_FILES.equals(c.tool())) {
            return Map.of();
        }
        JsonNode expect = c.expect();
        var scores = new LinkedHashMap<String, Boolean>();
        FIELDS.forEach((field, getter) -> {
            JsonNode expected = expect.get(field);
            if (expected != null && expected.isString() && "*".equals(expected.asString())) {
                return;
            }
            if ("period".equals(field)) {
                scores.put(
                        field, expectedRanges(expect).contains(rangeKey(CriteriaResolver.dateRange(args, TODAY_DATE))));
            } else if (!"sortOrder".equals(field) || expected != null || hasValue(expect.get("sortBy"))) {
                scores.put(field, matches(expected, getter.apply(args)));
            }
        });
        return scores;
    }

    /** 기대 기간이 뜻하는 날짜 범위들 — period 후보 × to 후보. 기간이 없으면 "none" */
    private static List<String> expectedRanges(JsonNode expect) {
        List<JsonNode> periods = options(expect.get("period"));
        List<JsonNode> tos = options(expect.get("to"));
        var keys = new ArrayList<String>();
        for (JsonNode period : periods) {
            for (JsonNode to : tos) {
                var args = new SearchFilesArgs(
                        null,
                        null,
                        null,
                        null,
                        period.isNull() ? null : Period.valueOf(period.asString()),
                        expect.has("days") ? expect.get("days").asInt() : null,
                        text(expect.get("from")),
                        text(to),
                        null,
                        null);
                keys.add(rangeKey(CriteriaResolver.dateRange(args, TODAY_DATE)));
            }
        }
        return keys;
    }

    private static List<JsonNode> options(JsonNode node) {
        if (node == null) {
            return List.of(JSON.nullNode());
        }
        var options = new ArrayList<JsonNode>();
        if (node.isArray()) {
            node.forEach(options::add);
        } else {
            options.add(node);
        }
        return options;
    }

    private static String text(JsonNode node) {
        return node == null || node.isNull() ? null : node.asString();
    }

    private static String rangeKey(LocalDate[] range) {
        return range == null ? "none" : range[0] + "~" + range[1];
    }

    private static boolean hasValue(JsonNode node) {
        return node != null
                && !node.isNull()
                && !(node.isArray() && node.isEmpty())
                && !(node.isString() && "*".equals(node.asString()));
    }

    private static boolean matches(JsonNode expected, Object actual) {
        if (expected == null || expected.isNull()) {
            return actual == null;
        }
        if (expected.isArray()) {
            for (JsonNode option : expected) {
                if (matches(option, actual)) {
                    return true;
                }
            }
            return false;
        }
        return actual != null && normalize(expected.asString()).equals(normalize(String.valueOf(actual)));
    }

    private static Boolean rewriteOk(Case c, String question) {
        if (c.mustContain().isEmpty()) {
            return null;
        }
        String text = normalize(question);
        return c.mustContain().stream().allMatch(term -> text.contains(normalize(term)));
    }

    private static String normalize(String text) {
        return text.replaceAll("[\"'‘’“”]", "").replaceAll("\\s+", " ").strip().toLowerCase(Locale.ROOT);
    }

    /** 수정일 내림차순은 서버 기본 정렬 — 비운 것과 결과가 같다 */
    private static boolean defaultSort(SearchFilesArgs args) {
        return args.sortBy() == ResourceSortField.UPDATE && args.sortOrder() != SortOrder.ASC;
    }

    private static Map<String, Function<SearchFilesArgs, Object>> fields() {
        var fields = new LinkedHashMap<String, Function<SearchFilesArgs, Object>>();
        fields.put("keyword", SearchFilesArgs::keyword);
        fields.put("fileType", SearchFilesArgs::fileType);
        fields.put("resourceType", SearchFilesArgs::resourceType);
        fields.put("owner", SearchFilesArgs::owner);
        // 기간은 날짜 범위로 채점한다(score) — 여기 getter 는 실패 표에만 쓴다
        fields.put("period", SearchFilesArgs::period);
        fields.put("sortBy", args -> defaultSort(args) ? null : args.sortBy());
        fields.put("sortOrder", args -> defaultSort(args) ? null : args.sortOrder());
        return fields;
    }

    /** 키는 환경변수로만 — 프록시가 넣어 주는 환경이면 비어 있어도 된다(자리 표시값을 보낸다) */
    private static OpenAiChatModel chatModel(String model) {
        var options = OpenAiChatOptions.builder()
                .apiKey(Optional.ofNullable(System.getenv("OPENAI_API_KEY"))
                        .filter(k -> !k.isBlank())
                        .orElse("injected-by-proxy"))
                .model(model)
                .maxRetries(2)
                // gpt-5.x 추론 모델은 none 으로(ChatCallOptions) — -Dllm.eval.reasoning-effort=none
                .reasoningEffort(System.getProperty("llm.eval.reasoning-effort"));
        Optional.ofNullable(System.getenv("OPENAI_BASE_URL"))
                .filter(u -> !u.isBlank())
                .ifPresent(options::baseUrl);
        return OpenAiChatModel.builder().options(options.build()).build();
    }

    private static List<Case> cases() throws IOException {
        try (InputStream in = AssistantRouteEvalTest.class.getResourceAsStream("/assistant/route-eval.jsonl")) {
            Objects.requireNonNull(in, "route-eval.jsonl");
            return new String(in.readAllBytes(), StandardCharsets.UTF_8)
                    .lines()
                    .filter(l -> !l.isBlank())
                    .map(l -> Case.of(JSON.readTree(l)))
                    .toList();
        }
    }

    record Case(
            String id,
            String question,
            List<QaTurn> history,
            String tool,
            JsonNode expect,
            List<String> mustContain,
            SearchFilesArgs previous) {

        static Case of(JsonNode node) {
            List<QaTurn> history = new ArrayList<>();
            node.path("history")
                    .forEach(t -> history.add(
                            new QaTurn(t.path("q").asString(), t.path("a").asString())));
            List<String> mustContain = new ArrayList<>();
            node.path("mustContain").forEach(t -> mustContain.add(t.asString()));
            return new Case(
                    node.path("id").asString(),
                    node.path("q").asString(),
                    history,
                    node.path("tool").asString(),
                    node.has("expect") ? node.get("expect") : JSON.createObjectNode(),
                    mustContain,
                    node.has("previous") ? SearchFilesArgs.from(node.get("previous")) : null);
        }
    }

    record Result(
            Case c,
            String tool,
            SearchFilesArgs args,
            Map<String, Boolean> fields,
            Boolean rewrite,
            long millis,
            String error,
            LlmUsage usage,
            String question) {

        Result(
                Case c,
                String tool,
                SearchFilesArgs args,
                Map<String, Boolean> fields,
                Boolean rewrite,
                long millis,
                String error) {
            this(c, tool, args, fields, rewrite, millis, error, null, null);
        }

        Result withUsage(LlmUsage usage) {
            return new Result(c, tool, args, fields, rewrite, millis, error, usage, question);
        }

        Result withQuestion(String question) {
            return new Result(c, tool, args, fields, rewrite, millis, error, usage, question);
        }

        boolean toolOk() {
            return c.tool().equals(tool);
        }

        boolean ok() {
            return toolOk() && !fields.containsValue(false) && !Boolean.FALSE.equals(rewrite);
        }
    }

    record Report(List<Result> results) {

        static Report of(List<Result> results) {
            return new Report(results);
        }

        double toolAccuracy() {
            return ratio(results.stream().filter(Result::toolOk).count(), results.size());
        }

        /** 도구를 맞게 고른 찾기 문항에서 필드별 */
        Map<String, Double> fieldAccuracy() {
            var accuracy = new LinkedHashMap<String, Double>();
            for (String field : Stream.concat(FIELDS.keySet().stream(), Stream.of("onPreviousResults"))
                    .toList()) {
                var scored = results.stream()
                        .map(r -> r.fields().get(field))
                        .filter(Objects::nonNull)
                        .toList();
                if (!scored.isEmpty()) {
                    accuracy.put(field, ratio(scored.stream().filter(b -> b).count(), scored.size()));
                }
            }
            return accuracy;
        }

        double rewriteAccuracy() {
            var scored = results.stream()
                    .filter(Result::toolOk)
                    .map(Result::rewrite)
                    .filter(Objects::nonNull)
                    .toList();
            return scored.isEmpty() ? 1.0 : ratio(scored.stream().filter(b -> b).count(), scored.size());
        }

        String markdown(String model) {
            var sb = new StringBuilder();
            long searchCases = results.stream()
                    .filter(r -> r.c().tool().equals(ChatModelAssistantRouter.SEARCH_FILES))
                    .count();
            sb.append("# Assistant route eval — ")
                    .append(model)
                    .append("\n\n")
                    .append("Cases: ")
                    .append(results.size())
                    .append(" (searchFiles ")
                    .append(searchCases)
                    .append(", askDocuments ")
                    .append(results.size() - searchCases)
                    .append("), today 2026-12-16 Asia/Seoul\n\n")
                    .append("| metric | value | target |\n|---|---|---|\n")
                    .append(row("tool", toolAccuracy(), TOOL_TARGET));
            fieldAccuracy()
                    .forEach((field, value) ->
                            sb.append(row(field, value, "period".equals(field) ? 1.0 : FIELD_TARGET)));
            sb.append(row("follow-up rewrite", rewriteAccuracy(), FIELD_TARGET));

            var millis = results.stream().mapToLong(Result::millis).sorted().toArray();
            var usages =
                    results.stream().map(Result::usage).filter(Objects::nonNull).toList();
            sb.append("\nLatency ms: p50 ")
                    .append(millis[millis.length / 2])
                    .append(", p95 ")
                    .append(millis[(int) Math.ceil(millis.length * 0.95) - 1])
                    .append(", max ")
                    .append(millis[millis.length - 1])
                    .append("\n")
                    .append("Tokens avg: input ")
                    .append(Math.round(usages.stream()
                            .mapToLong(LlmUsage::inputTokens)
                            .average()
                            .orElse(0)))
                    .append(", output ")
                    .append(Math.round(usages.stream()
                            .mapToLong(LlmUsage::outputTokens)
                            .average()
                            .orElse(0)))
                    .append("\n\n");

            var failures = results.stream().filter(r -> !r.ok()).toList();
            sb.append("## Failures (").append(failures.size()).append(")\n\n");
            if (!failures.isEmpty()) {
                sb.append("| id | question | expected | got | wrong |\n|---|---|---|---|---|\n");
                failures.forEach(r -> sb.append("| ")
                        .append(r.c().id())
                        .append(" | ")
                        .append(cell(r.c().question()))
                        .append(" | ")
                        .append(cell(r.c().tool() + " " + r.c().expect()
                                + (r.c().mustContain().isEmpty() ? "" : " ∋" + r.c().mustContain())))
                        .append(" | ")
                        .append(cell(got(r)))
                        .append(" | ")
                        .append(cell(wrong(r)))
                        .append(" |\n"));
            }
            return sb.toString();
        }

        private static String got(Result r) {
            if (r.error() != null) {
                return "error: " + r.error();
            }
            return r.tool() + " "
                    + (r.args() != null
                            ? compact(r.args())
                            : "\"" + r.question() + "\"" + (r.fields().isEmpty() ? "" : " " + r.fields()));
        }

        private static String wrong(Result r) {
            if (!r.toolOk()) {
                return "tool";
            }
            var wrong = r.fields().entrySet().stream()
                    .filter(e -> !e.getValue())
                    .map(Map.Entry::getKey)
                    .toList();
            return Boolean.FALSE.equals(r.rewrite()) ? "rewrite" : String.join(", ", wrong);
        }

        private static String compact(SearchFilesArgs args) {
            var parts = new ArrayList<String>();
            FIELDS.forEach((field, getter) ->
                    Optional.ofNullable(getter.apply(args)).ifPresent(v -> parts.add(field + "=" + v)));
            Optional.ofNullable(args.days()).ifPresent(v -> parts.add("days=" + v));
            Optional.ofNullable(args.from()).ifPresent(v -> parts.add("from=" + v));
            Optional.ofNullable(args.to()).ifPresent(v -> parts.add("to=" + v));
            if (args.refinePrevious()) {
                parts.add("refined");
            }
            return "{" + String.join(", ", parts) + "}";
        }

        private static String row(String metric, double value, double target) {
            return "| " + metric + " | " + String.format(Locale.ROOT, "%.1f%%", value * 100)
                    + (value >= target ? "" : " ❌") + " | " + String.format(Locale.ROOT, "%.0f%%", target * 100)
                    + " |\n";
        }

        private static String cell(String text) {
            return text.replace("|", "\\|").replace("\n", " ");
        }

        private static double ratio(long part, long whole) {
            return whole == 0 ? 1.0 : (double) part / whole;
        }
    }
}
