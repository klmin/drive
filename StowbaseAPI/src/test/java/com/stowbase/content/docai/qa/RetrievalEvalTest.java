package com.stowbase.content.docai.qa;

import static java.util.stream.Collectors.groupingBy;
import static java.util.stream.Collectors.joining;
import static java.util.stream.Collectors.toMap;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.AdditionalAnswers.delegatesTo;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;

import com.stowbase.content.docai.config.DocumentAiProperty;
import com.stowbase.content.docai.extract.Chunker;
import com.stowbase.content.docai.extract.DocumentChunk;
import com.stowbase.content.docai.extract.TikaTextExtractor;
import com.stowbase.content.docai.index.ChunkHit;
import com.stowbase.content.docai.index.Embedder;
import com.stowbase.content.docai.index.HashingEmbedder;
import com.stowbase.content.docai.index.IndexedChunk;
import com.stowbase.content.docai.index.IndexedFile;
import com.stowbase.content.docai.index.OpenSearchIndex;
import com.stowbase.content.docai.index.SearchIndex;
import com.stowbase.content.docai.index.SpringAiEmbedder;
import com.stowbase.content.docai.metrics.DocumentAiMetrics;
import com.stowbase.content.docai.qa.RetrievalEvalSet.Answer;
import com.stowbase.content.docai.qa.RetrievalEvalSet.Doc;
import com.stowbase.content.docai.qa.RetrievalEvalSet.Question;
import com.stowbase.content.docai.repository.DocumentRepository;
import com.stowbase.content.docai.tenant.DocumentAiTenantPolicy;
import com.stowbase.drive.application.file.properties.FileContentProperty;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.BitSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.ToDoubleFunction;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.ai.openai.OpenAiEmbeddingModel;
import org.springframework.ai.openai.OpenAiEmbeddingOptions;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;
import org.springframework.web.client.RestClient;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import tools.jackson.databind.json.JsonMapper;

/**
 * AI 묻기 적중률 측정 — 정답을 아는 질문으로 {@link DocumentQaService#evidences} 가 LLM 에 넘기는 근거를 채점한다
 * (docs/design/document-ai-measurement.md "AI 묻기 적중률"). 청크 나누기·색인·검색·순위 결합·설정 기본값은 운영 코드 그대로다.
 * 답변 문장은 채점하지 않는다. 손으로 돌린다(CI 제외, 외부 호출·비용):
 * <pre>
 *   OPENAI_API_KEY=... ./gradlew retrievalEval [-Dretrieval.eval.models=text-embedding-3-small:1536,text-embedding-3-large:3072]
 *   OPENAI_BASE_URL=http://localhost:11434/v1 ./gradlew retrievalEval -Dretrieval.eval.models=bge-m3:1024   (Ollama)
 *   ./gradlew retrievalEval -Dstowbase.document.chunk.size-tokens=400   (설정을 바꿔 비교. stowbase.document.qa.*·chunk.* 만 된다)
 *   ./gradlew retrievalEval -Dretrieval.eval.noise=0   (잡음 문서 수, 기본 300)
 *   ./gradlew retrievalEval -Dretrieval.eval.pages=폴더 -Dretrieval.eval.noise=0   (공개 PDF 세트. 받는 법은 측정 문서)
 *   ./gradlew retrievalEval -Dretrieval.eval.pages=폴더 -Dretrieval.eval.noise=0 -Dretrieval.eval.pairs=true   (여러 문서를 함께 봐야 하는 질문)
 *   ./gradlew retrievalEval -Dretrieval.eval.models=hash:256   (외부 호출 없이 동작만 확인)
 * </pre>
 * 결과: build/reports/retrieval-eval/{model}.md. 모델끼리 비교하는 용도라 합격선은 두지 않는다.
 */
@Tag("retrieval-eval")
@EnabledIfSystemProperty(named = "retrieval.eval", matches = "true")
class RetrievalEvalTest {

    private static final int ME = 1;
    private static final int TENANT = 1;
    private static final double[] SIMILARITIES = {0.0, 0.1, 0.2, 0.25, 0.3, 0.35, 0.4, 0.45, 0.5, 0.55, 0.6};

    /** 공개 PDF 세트의 폴더. 없으면 저장소의 지어낸 세트로 잰다 */
    private static final String PAGES = System.getProperty("retrieval.eval.pages");

    /** 공개 PDF 의 질문을 다른 문서끼리 둘씩 잇는다 */
    private static final boolean PAIRS = Boolean.getBoolean("retrieval.eval.pairs");

    /** 함께 재는 {전체 근거 수, 파일당 근거 수} */
    private static final int[][] LIMITS = {
        {6, 1}, {6, 2}, {6, 3}, {6, 4}, {6, 6}, {8, 2}, {8, 3}, {8, 4}, {10, 3}, {10, 4}, {10, 5}, {12, 4}, {12, 6}
    };

    /** 함께 재는 키워드 검색의 낱말 일치 비율 */
    private static final int[] TERM_MATCH_PERCENTS = {60, 50, 40, 30, 20, 10};

    private static final int NOISE = Integer.getInteger("retrieval.eval.noise", 300);

    /** 바꿔 재는 설정 — -Dstowbase.document.chunk.size-tokens=400 처럼 넘긴 것 */
    private static final Map<String, String> OVERRIDES = overrides();

    /** 운영 기본값에 바꿔 재는 설정만 덮은 것 */
    private static final DocumentAiProperty SETTINGS = new Binder(new MapConfigurationPropertySource(OVERRIDES))
            .bindOrCreate("stowbase.document", DocumentAiProperty.class);

    /** 운영과 같은 분석기(nori)가 든 이미지 — docker-compose.local.yml 이 만든다. nori 가 없는 이미지를 주면 cjk 로 잰다 */
    @SuppressWarnings("resource")
    private static final GenericContainer<?> OPENSEARCH = new GenericContainer<>(
                    System.getProperty("stowbase.test.opensearch.image", "stowbase-opensearch-nori:3.3.2"))
            .withEnv(Map.of(
                    "discovery.type", "single-node",
                    "DISABLE_SECURITY_PLUGIN", "true",
                    "DISABLE_INSTALL_DEMO_CONFIG", "true",
                    "cluster.routing.allocation.disk.threshold_enabled", "false",
                    "OPENSEARCH_JAVA_OPTS", "-Xms512m -Xmx512m"))
            .withExposedPorts(9200)
            .waitingFor(Wait.forHttp("/_cluster/health").forPort(9200).forStatusCode(200))
            .withStartupTimeout(Duration.ofMinutes(3));

    private static RetrievalEvalSet set;

    /** 색인한 청크 — 근거가 어느 쪽을 담고 있는지 본다({@link ChunkHit#key}) */
    private final Map<String, DocumentChunk> chunks = new HashMap<>();

    /** 모델 이름:차원 */
    record Model(String name, int dimensions) {

        static Model of(String spec) {
            int colon = spec.lastIndexOf(':');
            return new Model(spec.substring(0, colon), Integer.parseInt(spec.substring(colon + 1)));
        }

        @Override
        public String toString() {
            return name + "-" + dimensions;
        }
    }

    static Stream<Model> models() {
        return Arrays.stream(System.getProperty("retrieval.eval.models", "text-embedding-3-small:1536")
                        .split(","))
                .map(String::strip)
                .filter(spec -> !spec.isEmpty())
                .map(Model::of);
    }

    /**
     * @param first    가장 앞선 근거가 정답 문서인지
     * @param rr       처음 나온 정답 문서의 순위 역수(문서 단위). 없으면 0
     * @param docs     찾은 정답 문서 비율
     * @param passages 답이 적힌 청크까지 가져온 비율 — LLM 이 답할 수 있는지는 이 값이 정한다
     */
    private record Score(
            Question question, List<ChunkHit> evidences, boolean first, double rr, double docs, double passages) {}

    @BeforeAll
    static void start() {
        set = PAGES == null ? RetrievalEvalSet.load() : pages(Path.of(PAGES));
        OPENSEARCH.start();
    }

    @AfterAll
    static void stop() {
        OPENSEARCH.stop();
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("models")
    void 적중률(Model model) throws Exception {
        long started = System.nanoTime();
        Embedder embedder = cached(embedder(model));
        List<Doc> corpus = Stream.concat(set.docs().stream(), RetrievalEvalSet.noise(NOISE).stream())
                .toList();
        OpenSearchIndex index = index(model);
        index(corpus, embedder, index);

        double similarity = SETTINGS.qa().minSimilarity();
        SearchIndex keywordOnly = mock(SearchIndex.class, delegatesTo(index));
        doReturn(List.of()).when(keywordOnly).nearestChunks(any(), any(), anyInt(), anyDouble());
        SearchIndex vectorOnly = mock(SearchIndex.class, delegatesTo(index));
        doReturn(List.of()).when(vectorOnly).matchChunks(any(), any(), anyInt(), anyInt());

        List<Score> hybrid = run(index, embedder, similarity);
        var modes = new LinkedHashMap<String, List<Score>>();
        modes.put("키워드만", run(keywordOnly, embedder, similarity));
        modes.put("벡터만", run(vectorOnly, embedder, similarity));
        modes.put("**결합(운영 방식)**", hybrid);
        var bySimilarity = new LinkedHashMap<String, List<Score>>();
        for (double s : SIMILARITIES) {
            String label = "%.2f".formatted(s);
            bySimilarity.put(s == similarity ? "**" + label + "(설정값)**" : label, run(index, embedder, s));
        }

        var byLimit = new LinkedHashMap<String, List<Score>>();
        for (int[] limit : LIMITS) {
            boolean current = limit[0] == SETTINGS.qa().evidences()
                    && limit[1] == SETTINGS.qa().maxChunksPerFile();
            String label = "%d개, 파일당 %d개".formatted(limit[0], limit[1]);
            byLimit.put(
                    current ? "**" + label + "(설정값)**" : label, run(index, embedder, similarity, limit[0], limit[1]));
        }

        var byTermMatch = new LinkedHashMap<String, List<Score>>();
        for (int percent : TERM_MATCH_PERCENTS) {
            var service = service(
                    index,
                    embedder,
                    similarity,
                    SETTINGS.qa().evidences(),
                    SETTINGS.qa().maxChunksPerFile(),
                    percent);
            String label = percent + "%";
            byTermMatch.put(
                    percent == SETTINGS.qa().minTermMatchPercent() ? "**" + label + "(설정값)**" : label,
                    set.questions().stream()
                            .map(q -> score(q, service.evidences(ME, TENANT, q.q())))
                            .toList());
        }
        if (PAIRS) { // 질문을 완벽하게 나눴을 때의 상한 — 근거 자리는 질문마다 똑같이 나눈다
            for (int evidences : new int[] {6, 8, 10, 12}) {
                byLimit.put("나눠 검색, %d개".formatted(evidences), runSplit(index, embedder, similarity, evidences));
            }
        }

        String report = report(
                model,
                corpus.size(),
                modes,
                hybrid,
                bySimilarity,
                byLimit,
                byTermMatch,
                Duration.ofNanos(System.nanoTime() - started));
        Path file = Path.of("build/reports/retrieval-eval/" + label(model).replaceAll("[^A-Za-z0-9.-]+", "_") + ".md");
        Files.createDirectories(file.getParent());
        Files.writeString(file, report);
        System.out.println(report);
        assertThat(hybrid).hasSameSizeAs(set.questions());
    }

    private static RetrievalEvalSet pages(Path root) {
        var fileContent = new Binder(new MapConfigurationPropertySource(Map.of()))
                .bindOrCreate("file.content", FileContentProperty.class);
        try (var extractor = new TikaTextExtractor(SETTINGS.extract(), fileContent)) {
            var pages = RetrievalEvalSet.loadPages(root, extractor);
            return PAIRS ? pages.paired() : pages;
        }
    }

    private static Map<String, String> overrides() {
        var overrides = new TreeMap<String, String>();
        System.getProperties().stringPropertyNames().stream()
                .filter(key -> key.startsWith("stowbase.document."))
                .forEach(key -> {
                    // 반영되지 않는 설정을 받으면 보고서에 재지도 않은 조건이 적힌다
                    if (!key.startsWith("stowbase.document.qa.") && !key.startsWith("stowbase.document.chunk.")) {
                        throw new IllegalArgumentException("not supported by retrievalEval: " + key);
                    }
                    overrides.put(key, System.getProperty(key));
                });
        return overrides;
    }

    /** 색인이 실제로 고른 분석기 — OpenSearchIndex 의 auto 와 같은 판정 */
    private static String analyzer() {
        String plugins = RestClient.create(url())
                .get()
                .uri("/_cat/plugins?format=json")
                .retrieve()
                .body(String.class);
        return plugins != null && plugins.contains("analysis-nori") ? "nori" : "cjk";
    }

    private static String url() {
        return "http://" + OPENSEARCH.getHost() + ":" + OPENSEARCH.getMappedPort(9200);
    }

    /** 모델과 바꾼 조건 — 조건을 바꿔 재도 앞 결과를 덮지 않는다 */
    private static String label(Model model) {
        String changed = OVERRIDES.entrySet().stream()
                .map(e -> " " + e.getKey().substring("stowbase.document.".length()) + "=" + e.getValue())
                .collect(joining());
        return model
                + (PAGES == null ? "" : PAIRS ? " pairs" : " pages")
                + ("nori".equals(analyzer()) ? "" : " " + analyzer())
                + (NOISE == 300 ? "" : " noise=" + NOISE)
                + changed;
    }

    // ── 채점 ─────────────────────────────────────────────────────────────

    private List<Score> run(SearchIndex index, Embedder embedder, double minSimilarity) {
        return run(
                index,
                embedder,
                minSimilarity,
                SETTINGS.qa().evidences(),
                SETTINGS.qa().maxChunksPerFile());
    }

    private List<Score> run(
            SearchIndex index, Embedder embedder, double minSimilarity, int evidences, int maxChunksPerFile) {
        var service = service(index, embedder, minSimilarity, evidences, maxChunksPerFile);
        return set.questions().stream()
                .map(q -> score(q, service.evidences(ME, TENANT, q.q())))
                .toList();
    }

    private List<Score> runSplit(SearchIndex index, Embedder embedder, double minSimilarity, int evidences) {
        return set.questions().stream()
                .map(q -> {
                    int each = evidences / q.parts().size();
                    var service = service(
                            index,
                            embedder,
                            minSimilarity,
                            each,
                            Math.min(each, SETTINGS.qa().maxChunksPerFile()));
                    var hits = new LinkedHashMap<String, ChunkHit>();
                    q.parts().stream()
                            .flatMap(part -> service.evidences(ME, TENANT, part).stream())
                            .forEach(hit -> hits.putIfAbsent(hit.key(), hit));
                    return score(q, List.copyOf(hits.values()));
                })
                .toList();
    }

    private DocumentQaService service(
            SearchIndex index, Embedder embedder, double minSimilarity, int evidences, int maxChunksPerFile) {
        return service(
                index,
                embedder,
                minSimilarity,
                evidences,
                maxChunksPerFile,
                SETTINGS.qa().minTermMatchPercent());
    }

    private DocumentQaService service(
            SearchIndex index,
            Embedder embedder,
            double minSimilarity,
            int evidences,
            int maxChunksPerFile,
            int minTermMatchPercent) {
        var qa = SETTINGS.qa();
        return new DocumentQaService(
                mock(DocumentRepository.class), // 공유 없음(빈 집합)
                embedder,
                index,
                (requester, keys) -> Set.copyOf(keys),
                null,
                null,
                mock(DocumentAiTenantPolicy.class),
                new DocumentAiProperty.Qa(
                        qa.candidates(),
                        evidences,
                        maxChunksPerFile,
                        minSimilarity,
                        minTermMatchPercent,
                        qa.maxQuestionLength(),
                        qa.maxOutputTokens(),
                        qa.historyTurns(),
                        qa.historyAnswerChars(),
                        qa.condenseMaxOutputTokens()));
    }

    private Score score(Question question, List<ChunkHit> evidences) {
        List<String> found = evidences.stream()
                .map(hit -> docId(hit.resourceSeq()))
                .distinct()
                .toList();
        List<String> expected =
                question.answers().stream().map(Answer::doc).distinct().toList();
        int rank = IntStream.range(0, found.size())
                .filter(i -> expected.contains(found.get(i)))
                .findFirst()
                .orElse(-1);
        long passages = question.answers().stream()
                .filter(answer -> holds(
                        evidences.stream()
                                .filter(hit -> docId(hit.resourceSeq()).equals(answer.doc()))
                                .toList(),
                        answer,
                        question.kind()))
                .count();
        return new Score(
                question,
                evidences,
                rank == 0,
                rank < 0 ? 0 : 1.0 / (rank + 1),
                ratio(expected.stream().filter(found::contains).count(), expected.size()),
                ratio(passages, question.answers().size()));
    }

    /** @param hits 정답 문서에서 가져온 근거 */
    private boolean holds(List<ChunkHit> hits, Answer answer, String kind) {
        if (answer.page() == null) {
            return hits.stream().anyMatch(hit -> hit.content().contains(answer.text()));
        }
        if (hits.isEmpty() || RetrievalEvalSet.NO_TEXT.equals(kind)) { // 그 쪽을 찾아도 읽을 글자가 없다
            return false;
        }
        var content = set.docs().get((int) hits.getFirst().resourceSeq() - 1).content();
        var starts = content.pageStarts();
        int from = starts.get(answer.page() - 1);
        int to = answer.page() < starts.size()
                ? starts.get(answer.page())
                : content.text().length();
        var covered = new BitSet();
        hits.stream()
                .map(hit -> chunks.get(hit.key()))
                .forEach(chunk -> covered.set(chunk.charStart(), chunk.charEnd()));
        // 답이 쪽의 어디에 있는지는 모른다 — 근거를 모두 합쳐 그 쪽 글자의 절반 이상을 담아야 한다
        return covered.get(from, to).cardinality() * 2 >= to - from;
    }

    private static double ratio(long count, int total) {
        return total == 0 ? 0 : (double) count / total;
    }

    /** 리소스 번호 = 문서 순서 + 1. 잡음 문서는 정답 문서 뒤에 온다 */
    private String docId(long resourceSeq) {
        return resourceSeq <= set.docs().size()
                ? set.docs().get((int) resourceSeq - 1).id()
                : "noise-" + resourceSeq; // 문서마다 달라야 순위(MRR)가 맞다
    }

    // ── 색인 ─────────────────────────────────────────────────────────────

    private static OpenSearchIndex index(Model model) {
        String name = "eval-" + model.toString().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9-]", "-");
        String url = url();
        var defaults = SETTINGS.index();
        return new OpenSearchIndex(
                RestClient.builder().baseUrl(url).build(),
                JsonMapper.builder().build(),
                new DocumentAiProperty.Index(
                        url,
                        null,
                        null,
                        name + "-alias",
                        name,
                        defaults.shards(),
                        defaults.replicas(),
                        defaults.analyzer(),
                        defaults.connectTimeout(),
                        defaults.readTimeout(),
                        false),
                model.dimensions());
    }

    private void index(List<Doc> corpus, Embedder embedder, OpenSearchIndex index) {
        var chunker = Chunker.of(SETTINGS.chunk());
        List<List<DocumentChunk>> split =
                corpus.stream().map(doc -> chunker.split(doc.content())).toList();
        embedder.embed(split.stream()
                .flatMap(List::stream)
                .map(DocumentChunk::content)
                .distinct()
                .toList()); // 한 번에 묶어 캐시에 담는다
        for (int i = 0; i < corpus.size(); i++) {
            long resourceSeq = i + 1;
            split.get(i).forEach(chunk -> chunks.put(resourceSeq + ":" + chunk.chunkNo(), chunk));
            List<String> contents =
                    split.get(i).stream().map(DocumentChunk::content).toList();
            List<float[]> vectors = embedder.embed(contents);
            var file = new IndexedFile(
                    TENANT,
                    ME,
                    resourceSeq,
                    List.of(),
                    corpus.get(i).name(),
                    "docx",
                    null,
                    1,
                    Instant.EPOCH,
                    1,
                    "eval");
            index.replaceDocument(
                    file,
                    null,
                    IntStream.range(0, contents.size())
                            .mapToObj(n -> new IndexedChunk(n, contents.get(n), null, vectors.get(n)))
                            .toList());
        }
        index.refresh();
    }

    // ── 임베딩 ───────────────────────────────────────────────────────────

    private static Embedder embedder(Model model) {
        var property = new DocumentAiProperty.Embedding(
                "hash".equals(model.name()) ? "hash" : "openai", model.name(), model.dimensions(), 64);
        var metrics = new DocumentAiMetrics(new SimpleMeterRegistry());
        if (property.isHash()) {
            return new HashingEmbedder(property, metrics);
        }
        // 키는 환경변수로만 — 프록시가 넣어 주는 환경이면 비어 있어도 된다(자리 표시값을 보낸다)
        var options = OpenAiEmbeddingOptions.builder()
                .apiKey(env("OPENAI_API_KEY").orElse("injected-by-proxy"))
                .model(model.name())
                .timeout(Duration.ofMinutes(10)) // CPU 로 도는 로컬 모델은 한 묶음에 몇 분 걸린다
                .maxRetries(2);
        env("OPENAI_BASE_URL").ifPresent(options::baseUrl);
        return new SpringAiEmbedder(new OpenAiEmbeddingModel(options.build()), property, metrics);
    }

    private static Optional<String> env(String name) {
        return Optional.ofNullable(System.getenv(name)).filter(value -> !value.isBlank());
    }

    /** 같은 글은 한 번만 보낸다 — 하한을 바꿔 가며 여러 번 재도 호출이 늘지 않는다 */
    private static Embedder cached(Embedder embedder) {
        var cache = new HashMap<String, float[]>();
        return new Embedder() {
            @Override
            public List<float[]> embed(List<String> texts) {
                List<String> missing = texts.stream()
                        .filter(t -> !cache.containsKey(t))
                        .distinct()
                        .toList();
                for (int from = 0; from < missing.size(); from += 64) {
                    List<String> batch = missing.subList(from, Math.min(missing.size(), from + 64));
                    List<float[]> vectors = embedder.embed(batch);
                    IntStream.range(0, batch.size()).forEach(i -> cache.put(batch.get(i), vectors.get(i)));
                }
                return texts.stream().map(cache::get).toList();
            }

            @Override
            public String modelName() {
                return embedder.modelName();
            }

            @Override
            public int dimensions() {
                return embedder.dimensions();
            }
        };
    }

    // ── 보고서 ───────────────────────────────────────────────────────────

    private static final Map<String, String> KINDS = new LinkedHashMap<>();

    static {
        KINDS.put("keyword", "낱말이 겹치는 질문");
        KINDS.put("paraphrase", "바꿔 말한 질문");
        KINDS.put("deep", "긴 문서의 뒤쪽");
        KINDS.put("similar", "비슷한 문서 구분");
        KINDS.put("code", "오류 코드·영문");
        KINDS.put("multi", "정답이 둘 이상");
        KINDS.put(RetrievalEvalSet.PAIR, "다른 문서의 질문 둘");
        KINDS.put("paragraph", "문단");
        KINDS.put("text", "문단(의료)");
        KINDS.put("table", "표");
        KINDS.put("image", "그림");
        KINDS.put(RetrievalEvalSet.NO_TEXT, "글자가 안 뽑히는 쪽");
    }

    private String report(
            Model model,
            int files,
            Map<String, List<Score>> modes,
            List<Score> hybrid,
            Map<String, List<Score>> bySimilarity,
            Map<String, List<Score>> byLimit,
            Map<String, List<Score>> byTermMatch,
            Duration elapsed) {
        var out = new StringBuilder();
        out.append("# AI 묻기 적중률 — %s\n\n".formatted(label(model)));
        out.append("문서 %d개(잡음 %d개 포함), 질문 %d개, 근거 상위 %d개, 분석기 %s, %d초\n\n"
                .formatted(
                        files,
                        files - set.docs().size(),
                        set.questions().size(),
                        SETTINGS.qa().evidences(),
                        analyzer(),
                        elapsed.toSeconds()));
        out.append("- 1위: 가장 앞선 근거가 정답 문서. MRR: 정답 문서 순위의 역수 평균\n")
                .append(
                        "- 문서: 근거에 든 정답 문서 비율. **답**: 답이 적힌 청크(공개 PDF 는 답이 있는 쪽의 절반 이상)까지 근거에 든 비율(LLM 이 답할 수 있는 상한). 모두: 정답이 둘 이상이어도 빠짐없이 든 질문의 비율\n")
                .append("- 무관 차단: 답이 없는 질문 가운데 근거가 0건이라 LLM 을 부르지 않은 비율. 나머지는 LLM 이 '자료에 없음'으로 걸러야 한다\n\n");
        table(out, "검색 방식", modes);
        Map<String, List<Score>> kinds = hybrid.stream()
                .filter(RetrievalEvalTest::answerable)
                .collect(groupingBy(s -> s.question().kind()));
        table(
                out,
                "질문 종류",
                KINDS.entrySet().stream()
                        .filter(e -> kinds.containsKey(e.getKey()))
                        .collect(toMap(
                                Map.Entry::getValue, e -> kinds.get(e.getKey()), (a, b) -> a, LinkedHashMap::new)));
        table(out, "유사도 하한", bySimilarity);
        table(out, "근거 수", byLimit);
        table(out, "낱말 일치 비율", byTermMatch);
        out.append("## 답을 못 가져온 질문(결합)\n\n| id | 종류 | 질문 | 정답 | 가져온 근거 |\n|---|---|---|---|---|\n");
        hybrid.stream()
                .filter(s -> answerable(s) && s.passages() < 1)
                .forEach(s -> out.append("| %s | %s | %s | %s | %s |\n"
                        .formatted(
                                s.question().id(),
                                s.question().kind(),
                                s.question().q(),
                                s.question().answers().stream()
                                        .map(Answer::doc)
                                        .distinct()
                                        .collect(joining(", ")),
                                s.evidences().stream()
                                        .map(hit -> docId(hit.resourceSeq()))
                                        .collect(joining(", ")))));
        return out.toString();
    }

    private static void table(StringBuilder out, String title, Map<String, List<Score>> rows) {
        out.append("## %s별\n\n| %s | 질문 | 1위 | MRR | 문서 | 답 | 모두 | 무관 차단 |\n|---|---|---|---|---|---|---|---|\n"
                .formatted(title, title));
        rows.forEach((label, scores) -> {
            List<Score> answerable =
                    scores.stream().filter(RetrievalEvalTest::answerable).toList();
            List<Score> none = scores.stream().filter(s -> !answerable(s)).toList();
            out.append("| %s | %d | %s | %.3f | %s | %s | %s | %s |\n"
                    .formatted(
                            label,
                            answerable.size(),
                            percent(answerable, s -> s.first() ? 1 : 0),
                            average(answerable, Score::rr),
                            percent(answerable, Score::docs),
                            percent(answerable, Score::passages),
                            percent(answerable, s -> s.passages() == 1 ? 1 : 0),
                            none.isEmpty()
                                    ? "-"
                                    : percent(none, s -> s.evidences().isEmpty() ? 1 : 0)));
        });
        out.append('\n');
    }

    private static boolean answerable(Score score) {
        return !score.question().answers().isEmpty();
    }

    private static String percent(List<Score> scores, ToDoubleFunction<Score> value) {
        return "%.1f%%".formatted(100 * average(scores, value));
    }

    private static double average(List<Score> scores, ToDoubleFunction<Score> value) {
        return scores.stream().mapToDouble(value).average().orElse(0);
    }
}
