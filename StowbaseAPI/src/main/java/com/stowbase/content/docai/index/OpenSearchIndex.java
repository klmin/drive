package com.stowbase.content.docai.index;

import com.stowbase.content.docai.config.DocumentAiProperty;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * OpenSearch 색인(REST + Jackson 3). opensearch-java 대신 직접 부르는 이유: 그 클라이언트의 기본 매퍼가 Jackson 2 라
 * 앱 코드는 Jackson 3 만 쓴다는 빌드 방침(컴파일 클래스패스에서 Jackson 2 제외)과 맞지 않고, 쓰는 API(bulk·by-query·search)가 몇 개 안 된다.
 * <p>
 * 인덱스: alias(stowbase-docs) → stowbase-docs-v1. 매핑 변경은 v2 생성 → PG 에서 재색인 → alias 교체.
 * 분석기: auto 면 nori 플러그인이 있을 때 nori(형태소, 조사 제거), 없으면 cjk(바이그램) — 플러그인 없는 설치처에서도 기동은 되게.
 * 상위 경로(ancestor_seqs)는 keyword 문자열 — 질의 필터(terms)와 이동 스크립트에서 숫자 타입이 섞이지 않게.
 */
@Slf4j
public class OpenSearchIndex implements SearchIndex {

    static final String FILE = "FILE";
    static final String CHUNK = "CHUNK";
    /** charset 을 밝힌다 — 없으면 String 본문이 ISO-8859-1 로 나가 한글이 깨진다 */
    private static final MediaType JSON = new MediaType(MediaType.APPLICATION_JSON, StandardCharsets.UTF_8);

    private static final MediaType NDJSON = new MediaType("application", "x-ndjson", StandardCharsets.UTF_8);

    /** 폴더 이동: 상위 경로에서 폴더 위치 앞부분을 새 경로로 갈아 끼우고 소유자를 바꾼다 */
    private static final String MOVE_SCRIPT = """
            def a = ctx._source.ancestor_seqs;
            int i = a == null ? -1 : a.indexOf(params.folder);
            if (i >= 0) { def n = new ArrayList(params.prefix); n.addAll(a.subList(i, a.size())); ctx._source.ancestor_seqs = n; }
            ctx._source.drive_user_seq = params.owner;
            """;

    private static final String META_SCRIPT = """
            ctx._source.name = params.name; ctx._source.ancestor_seqs = params.ancestors; ctx._source.drive_user_seq = params.owner;
            ctx._source.tenant_seq = params.tenant; ctx._source.updated_at = params.updated_at;
            """;

    /** 흩어진 낱말 찾기의 상한 — 가장 드문 낱말에서 확인할 파일 수, 낱말 수 */
    private static final int MAX_SPREAD_CANDIDATES = 1000;

    private static final int MAX_SPREAD_WORDS = 10;

    private final RestClient client;
    private final JsonMapper jsonMapper;
    private final DocumentAiProperty.Index property;
    private final int dimensions;
    private volatile boolean ensured;

    public OpenSearchIndex(
            RestClient client, JsonMapper jsonMapper, DocumentAiProperty.Index property, int dimensions) {
        this.client = client;
        this.jsonMapper = jsonMapper;
        this.property = property;
        this.dimensions = dimensions;
    }

    // ── 인덱스 ────────────────────────────────────────────────────────────

    @Override
    public void ensureIndex() {
        if (exists(property.alias())) {
            ensured = true;
            return;
        }
        String analyzer = resolveAnalyzer();
        try {
            client.put()
                    .uri("/{index}", property.name())
                    .contentType(JSON)
                    .body(jsonMapper.writeValueAsString(indexDefinition(analyzer)))
                    .retrieve()
                    .toBodilessEntity();
            log.info(
                    "[OpenSearchIndex] created index {} (alias {}, analyzer {}, dimensions {})",
                    property.name(),
                    property.alias(),
                    analyzer,
                    dimensions);
        } catch (HttpClientErrorException e) {
            if (!e.getResponseBodyAsString().contains("resource_already_exists_exception")) {
                throw e;
            }
        }
        ensured = true;
    }

    /** 첫 쓰기 때 한 번 — OpenSearch 가 앱보다 늦게 떠도 기동은 되게 */
    private void ensureOnce() {
        if (!ensured) {
            ensureIndex();
        }
    }

    private boolean exists(String name) {
        return client.head()
                .uri("/{name}", name)
                .exchange((req, res) -> res.getStatusCode().is2xxSuccessful());
    }

    private String resolveAnalyzer() {
        String configured = property.analyzer();
        if (!"auto".equalsIgnoreCase(configured)) {
            return configured.toLowerCase();
        }
        String plugins =
                client.get().uri("/_cat/plugins?format=json").retrieve().body(String.class);
        return plugins != null && plugins.contains("analysis-nori") ? "nori" : "cjk";
    }

    private Map<String, Object> indexDefinition(String analyzer) {
        Map<String, Object> analysis = "nori".equals(analyzer)
                ? Map.of(
                        "tokenizer", Map.of("nori_mixed", Map.of("type", "nori_tokenizer", "decompound_mode", "mixed")),
                        "analyzer",
                                Map.of(
                                        "korean",
                                        Map.of(
                                                "type",
                                                "custom",
                                                "tokenizer",
                                                "nori_mixed",
                                                "filter",
                                                List.of("nori_part_of_speech", "nori_readingform", "lowercase"))))
                : Map.of("analyzer", Map.of("korean", Map.of("type", "cjk")));
        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put("doc_type", Map.of("type", "keyword"));
        properties.put("tenant_seq", Map.of("type", "integer"));
        properties.put("drive_user_seq", Map.of("type", "integer"));
        properties.put("resource_seq", Map.of("type", "long"));
        properties.put("ancestor_seqs", Map.of("type", "keyword"));
        properties.put(
                "name",
                Map.of(
                        "type",
                        "text",
                        "analyzer",
                        "korean",
                        "fields",
                        Map.of("keyword", Map.of("type", "keyword", "ignore_above", 512))));
        properties.put("ext", Map.of("type", "keyword"));
        properties.put("content_type", Map.of("type", "keyword"));
        properties.put("size", Map.of("type", "long"));
        properties.put("updated_at", Map.of("type", "date"));
        properties.put("version_number", Map.of("type", "integer"));
        properties.put("content_rev", Map.of("type", "keyword"));
        properties.put("chunk_no", Map.of("type", "integer"));
        properties.put("page_no", Map.of("type", "integer"));
        properties.put("content", Map.of("type", "text", "analyzer", "korean"));
        properties.put(
                "embedding",
                Map.of(
                        "type",
                        "knn_vector",
                        "dimension",
                        dimensions,
                        "method",
                        Map.of(
                                "name",
                                "hnsw",
                                "space_type",
                                "cosinesimil",
                                "engine",
                                "lucene",
                                "parameters",
                                Map.of("ef_construction", 128, "m", 16))));
        return Map.of(
                "settings",
                        Map.of(
                                "index",
                                Map.of(
                                        "number_of_shards",
                                        property.shards(),
                                        "number_of_replicas",
                                        property.replicas(),
                                        "knn",
                                        true),
                                "analysis",
                                analysis),
                "mappings", Map.of("dynamic", "strict", "properties", properties),
                "aliases", Map.of(property.alias(), Map.of()));
    }

    // ── 쓰기 ─────────────────────────────────────────────────────────────

    @Override
    public void replaceDocument(IndexedFile file, float[] fileVector, List<IndexedChunk> chunks) {
        ensureOnce();
        StringBuilder bulk = new StringBuilder();
        Map<String, Object> meta = metaFields(file);
        Map<String, Object> fileDoc = withType(meta, FILE);
        if (fileVector != null) {
            fileDoc.put("embedding", fileVector);
        }
        appendIndex(bulk, fileId(file.resourceSeq()), fileDoc);
        for (IndexedChunk chunk : chunks) {
            Map<String, Object> doc = withType(meta, CHUNK);
            doc.put("chunk_no", chunk.chunkNo());
            doc.put("page_no", chunk.pageNo());
            doc.put("content", chunk.content());
            if (chunk.embedding() != null) {
                doc.put("embedding", chunk.embedding());
            }
            appendIndex(bulk, "c-" + file.resourceSeq() + "-" + file.versionNumber() + "-" + chunk.chunkNo(), doc);
        }
        JsonNode response = jsonMapper.readTree(client.post()
                .uri("/_bulk?refresh={refresh}", property.refreshOnWrite())
                .contentType(NDJSON)
                .body(bulk.toString())
                .retrieve()
                .body(String.class));
        if (response.path("errors").asBoolean(false)) {
            throw new IllegalStateException("OpenSearch bulk failed: " + firstBulkError(response));
        }
        // 같은 파일의 옛 내용 청크(덮어쓰기로 청크 수가 줄었거나 버전이 바뀐 경우)
        deleteByQuery(Map.of(
                "bool",
                Map.of(
                        "filter", List.of(Map.of("term", Map.of("resource_seq", file.resourceSeq()))),
                        "must_not", List.of(Map.of("term", Map.of("content_rev", file.contentRev()))))));
    }

    @Override
    public void updateFileMeta(IndexedFile meta) {
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("name", meta.name());
        params.put("ancestors", ancestors(meta.ancestorSeqs()));
        params.put("owner", meta.driveUserSeq());
        params.put("tenant", meta.tenantSeq());
        params.put(
                "updated_at", meta.updatedAt() == null ? null : meta.updatedAt().toString());
        updateByQuery(Map.of("term", Map.of("resource_seq", meta.resourceSeq())), META_SCRIPT, params);
    }

    @Override
    public void moveSubtree(long folderSeq, List<Long> newPrefix, int driveUserSeq) {
        updateByQuery(
                Map.of("term", Map.of("ancestor_seqs", Long.toString(folderSeq))),
                MOVE_SCRIPT,
                Map.of("folder", Long.toString(folderSeq), "prefix", ancestors(newPrefix), "owner", driveUserSeq));
    }

    @Override
    public void deleteResources(Collection<Long> resourceSeqs) {
        if (!resourceSeqs.isEmpty()) {
            deleteByQuery(Map.of("terms", Map.of("resource_seq", resourceSeqs)));
        }
    }

    @Override
    public void deleteSubtree(long folderSeq) {
        deleteByQuery(Map.of("term", Map.of("ancestor_seqs", Long.toString(folderSeq))));
    }

    @Override
    public void deleteByOwner(int driveUserSeq) {
        deleteByQuery(Map.of("term", Map.of("drive_user_seq", driveUserSeq)));
    }

    @Override
    public void refresh() {
        client.post().uri("/{alias}/_refresh", property.alias()).retrieve().toBodilessEntity();
    }

    // ── 검색 ─────────────────────────────────────────────────────────────

    @Override
    public List<ChunkHit> matchChunks(String text, SearchScope scope, int size, int minTermMatchPercent) {
        // 낱말 2개까지는 모두, 그보다 많으면 비율 이상 — 질문의 흔한 낱말 하나만 겹친 청크를 거른다.
        // 양수 비율("60%")은 내림이라 낱말 3개에 1개만 맞아도 통과한다 → '빠져도 되는 비율'(음수)로 써서 올림이 되게 한다
        Map<String, Object> multiMatch = Map.of(
                "query",
                text,
                "fields",
                List.of("content", "name^2"),
                "minimum_should_match",
                "2<-" + (100 - minTermMatchPercent) + "%");
        Map<String, Object> query = Map.of(
                "bool",
                Map.of(
                        "must", List.of(Map.of("multi_match", multiMatch)),
                        "filter", List.of(scopeFilter(scope))));
        return chunkHits(Map.of("query", query, "size", size, "_source", Map.of("excludes", List.of("embedding"))));
    }

    @Override
    public List<ChunkHit> nearestChunks(float[] vector, SearchScope scope, int size, double minSimilarity) {
        // lucene 엔진 kNN 의 filter 는 탐색 중에 거른다(사후 필터가 아님) — 권한 밖 문서가 많아도 size 개를 채운다
        Map<String, Object> knn =
                Map.of("embedding", Map.of("vector", vector, "k", size, "filter", scopeFilter(scope)));
        return chunkHits(Map.of(
                "query",
                Map.of("knn", knn),
                "min_score",
                cosineScore(minSimilarity),
                "size",
                size,
                "_source",
                Map.of("excludes", List.of("embedding"))));
    }

    @Override
    public Optional<float[]> fileVector(long resourceSeq) {
        JsonNode hit = hits(Map.of(
                        "query",
                        Map.of("ids", Map.of("values", List.of(fileId(resourceSeq)))),
                        "_source",
                        List.of("embedding"),
                        "size",
                        1))
                .path(0);
        JsonNode embedding = hit.path("_source").path("embedding");
        if (!embedding.isArray() || embedding.isEmpty()) {
            return Optional.empty();
        }
        float[] vector = new float[embedding.size()];
        for (int i = 0; i < vector.length; i++) {
            vector[i] = embedding.get(i).floatValue();
        }
        return Optional.of(vector);
    }

    @Override
    public List<SimilarFile> nearestFiles(
            float[] vector, SearchScope scope, int size, double minSimilarity, long excludeResourceSeq) {
        // 기준 파일은 탐색 중에 뺀다 — 결과에서 지우면 자기 자신이 한 자리를 차지해 size 를 못 채운다
        Map<String, Object> filter = Map.of(
                "bool",
                Map.of(
                        "filter", List.of(scopeFilter(scope, FILE)),
                        "must_not", List.of(Map.of("term", Map.of("resource_seq", excludeResourceSeq)))));
        Map<String, Object> knn = Map.of("embedding", Map.of("vector", vector, "k", size, "filter", filter));
        List<SimilarFile> files = new ArrayList<>();
        for (JsonNode hit : hits(Map.of(
                "query",
                Map.of("knn", knn),
                "min_score",
                cosineScore(minSimilarity),
                "size",
                size,
                "_source",
                List.of("drive_user_seq", "resource_seq", "name")))) {
            JsonNode source = hit.path("_source");
            files.add(new SimilarFile(
                    source.path("drive_user_seq").asInt(),
                    source.path("resource_seq").asLong(),
                    source.path("name").asString(),
                    cosineSimilarity(hit.path("_score").asDouble())));
        }
        return files;
    }

    /** cosinesimil 공간의 점수는 (1 + 코사인) / 2 — 유사도 하한을 점수 하한으로 바꾼다 */
    static double cosineScore(double similarity) {
        return (1 + similarity) / 2;
    }

    static double cosineSimilarity(double score) {
        return score * 2 - 1;
    }

    private static String fileId(long resourceSeq) {
        return "f-" + resourceSeq;
    }

    @Override
    public List<FileMatch> matchFiles(String text, SearchScope scope, int size) {
        // 낱말이 모두 들어간 청크(and) — 검색창 기대와 같게. 낱말이 가까이 모인 파일이 앞선다
        List<FileMatch> matches = new ArrayList<>(bestChunkPerFile(
                Map.of(
                        "must", List.of(matchAllTerms(text, false)),
                        "filter", List.of(scopeFilter(scope))),
                size));
        if (matches.size() < size) {
            try {
                matches.addAll(matchAcrossChunks(words(text), scope, matches, size - matches.size()));
            } catch (RestClientException e) { // 더 찾기가 실패해도 이미 찾은 파일은 준다
                log.warn("[OpenSearchIndex] cross-chunk match failed, returning {} matches", matches.size(), e);
            }
        }
        return matches;
    }

    /**
     * 낱말이 여러 청크에 흩어진 파일 — 앞쪽의 "계약서" 와 뒤쪽의 "위약금" 처럼. 가장 드문 낱말의 파일에서 시작해 나머지 낱말도 모두 있는 것만 남긴다.
     * 파일 전체 본문을 색인에 따로 두지 않아 재색인이 필요 없다. 대신 드문 낱말조차 {@link #MAX_SPREAD_CANDIDATES} 개 넘는 파일에 있으면 일부만 본다.
     */
    private List<FileMatch> matchAcrossChunks(List<String> words, SearchScope scope, List<FileMatch> found, int size) {
        if (words.size() < 2 || words.size() > MAX_SPREAD_WORDS) {
            return List.of();
        }
        Map<String, Object> inScope = Map.of("filter", List.of(scopeFilter(scope)));
        List<Long> chunkCounts = countByWord(aggregate(inScope, wordFilters(words)), words);
        long fewest = Collections.min(chunkCounts);
        if (fewest == 0) {
            return List.of();
        }

        String rarest = words.get(chunkCounts.indexOf(fewest));
        Map<String, Object> withRarest = Map.of(
                "filter", List.of(scopeFilter(scope), matchAllTerms(rarest, true)),
                "must_not",
                        List.of(resourceIn(
                                found.stream().map(FileMatch::resourceSeq).toList())));
        List<Long> candidates = files(aggregate(withRarest, byFile(MAX_SPREAD_CANDIDATES, Map.of())))
                .map(OpenSearchIndex::resourceSeq)
                .toList();
        if (candidates.isEmpty()) {
            return List.of();
        }

        Map<String, Object> amongCandidates = Map.of("filter", List.of(scopeFilter(scope), resourceIn(candidates)));
        List<Long> covered = files(aggregate(amongCandidates, byFile(candidates.size(), wordFilters(words))))
                .filter(file -> !countByWord(file, words).contains(0L))
                .map(OpenSearchIndex::resourceSeq)
                .toList();
        if (covered.isEmpty()) {
            return List.of();
        }
        return bestChunkPerFile(
                Map.of(
                        "should",
                                words.stream()
                                        .map(word -> matchAllTerms(word, false))
                                        .toList(),
                        "minimum_should_match", 1,
                        "filter", List.of(scopeFilter(scope), resourceIn(covered))),
                size);
    }

    /** 파일당 최고 점수 청크 하나(collapse), 하이라이트는 HTML 이스케이프 + {@code <em>} */
    private List<FileMatch> bestChunkPerFile(Map<String, Object> bool, int size) {
        Map<String, Object> body = Map.of(
                "query", Map.of("bool", bool),
                "collapse", Map.of("field", "resource_seq"),
                "highlight",
                        Map.of(
                                "encoder",
                                "html",
                                "pre_tags",
                                List.of("<em>"),
                                "post_tags",
                                List.of("</em>"),
                                "fields",
                                Map.of(
                                        "content",
                                        Map.of("fragment_size", 120, "number_of_fragments", 1, "no_match_size", 120))),
                "size", size,
                "_source", List.of("drive_user_seq", "resource_seq"));
        List<FileMatch> matches = new ArrayList<>();
        for (JsonNode hit : hits(body)) {
            JsonNode source = hit.path("_source");
            JsonNode fragment = hit.path("highlight").path("content").path(0);
            matches.add(new FileMatch(
                    source.path("drive_user_seq").asInt(),
                    source.path("resource_seq").asLong(),
                    fragment.isMissingNode() ? null : fragment.asString()));
        }
        return matches;
    }

    private static List<String> words(String text) {
        return Arrays.stream(text.strip().split("\\s+")).distinct().toList();
    }

    /** @param ignorable 분석기가 버리는 낱말(조사·기호뿐)을 '있음' 으로 볼지 — 아니면 그런 낱말은 아무것도 찾지 않는다 */
    private static Map<String, Object> matchAllTerms(String text, boolean ignorable) {
        return Map.of(
                "match",
                Map.of(
                        "content",
                        Map.of("query", text, "operator", "and", "zero_terms_query", ignorable ? "all" : "none")));
    }

    private static Map<String, Object> resourceIn(List<Long> resourceSeqs) {
        return Map.of("terms", Map.of("resource_seq", resourceSeqs));
    }

    private static Map<String, Object> wordFilters(List<String> words) {
        Map<String, Object> filters = new LinkedHashMap<>();
        for (int i = 0; i < words.size(); i++) {
            filters.put("w" + i, Map.of("filter", matchAllTerms(words.get(i), true)));
        }
        return filters;
    }

    private static List<Long> countByWord(JsonNode aggregations, List<String> words) {
        return IntStream.range(0, words.size())
                .mapToObj(i -> aggregations.path("w" + i).path("doc_count").asLong())
                .toList();
    }

    private static Map<String, Object> byFile(int size, Map<String, Object> perFile) {
        return Map.of("files", Map.of("terms", Map.of("field", "resource_seq", "size", size), "aggs", perFile));
    }

    private static Stream<JsonNode> files(JsonNode aggregations) {
        return aggregations.path("files").path("buckets").valueStream();
    }

    private static long resourceSeq(JsonNode bucket) {
        return bucket.path("key").asLong();
    }

    private JsonNode aggregate(Map<String, Object> bool, Map<String, Object> aggregations) {
        return searchOrEmpty(Map.of("size", 0, "query", Map.of("bool", bool), "aggs", aggregations))
                .path("aggregations");
    }

    /** 설계 §4-3: CHUNK AND tenant_seq = T AND (drive_user_seq = me OR resource_seq ∈ S OR ancestor_seqs ∈ S) [AND 범위] */
    static Map<String, Object> scopeFilter(SearchScope scope) {
        return scopeFilter(scope, CHUNK);
    }

    /** 권한 필터 — docType 문서만(청크 검색은 CHUNK, 유사 문서는 FILE) */
    static Map<String, Object> scopeFilter(SearchScope scope, String docType) {
        List<Map<String, Object>> must = new ArrayList<>();
        must.add(Map.of("term", Map.of("doc_type", docType)));
        if (scope.tenantSeq() != null) {
            must.add(Map.of("term", Map.of("tenant_seq", scope.tenantSeq())));
        }
        if (!scope.within().isEmpty()) {
            must.add(subtree(scope.within()));
        }
        List<Map<String, Object>> access = new ArrayList<>();
        access.add(Map.of("term", Map.of("drive_user_seq", scope.userSeq())));
        if (!scope.sharedRoots().isEmpty()) {
            access.addAll(subtreeClauses(scope.sharedRoots()));
        }
        return Map.of("bool", Map.of("filter", must, "should", access, "minimum_should_match", 1));
    }

    /** 리소스 자신 또는 그 아래(폴더면 하위 전체) */
    private static Map<String, Object> subtree(Set<Long> roots) {
        return Map.of("bool", Map.of("should", subtreeClauses(roots), "minimum_should_match", 1));
    }

    private static List<Map<String, Object>> subtreeClauses(Set<Long> roots) {
        List<Long> sorted = roots.stream().sorted().toList();
        return List.of(
                Map.of("terms", Map.of("resource_seq", sorted)),
                Map.of("terms", Map.of("ancestor_seqs", ancestors(sorted))));
    }

    private List<ChunkHit> chunkHits(Map<String, Object> body) {
        List<ChunkHit> hits = new ArrayList<>();
        for (JsonNode hit : hits(body)) {
            JsonNode source = hit.path("_source");
            JsonNode page = source.path("page_no");
            hits.add(new ChunkHit(
                    source.path("drive_user_seq").asInt(),
                    source.path("resource_seq").asLong(),
                    source.path("name").asString(),
                    source.path("chunk_no").asInt(),
                    page.isNumber() ? page.asInt() : null,
                    source.path("content").asString(),
                    hit.path("_score").asDouble()));
        }
        return hits;
    }

    private JsonNode hits(Map<String, Object> body) {
        return searchOrEmpty(body).path("hits").path("hits");
    }

    private JsonNode searchOrEmpty(Map<String, Object> body) {
        try {
            return search(body);
        } catch (HttpClientErrorException e) {
            if (e.getStatusCode() == HttpStatus.NOT_FOUND) { // 아직 아무것도 색인하지 않았다
                return jsonMapper.createObjectNode();
            }
            throw e;
        }
    }

    // ── 읽기(테스트·관리용 원시 질의) ───────────────────────────────────

    /** 원시 검색 — 응답 JSON. 검색 API(전체 검색·Q&A)는 이 위에 얹는다 */
    public JsonNode search(Map<String, Object> body) {
        return jsonMapper.readTree(client.post()
                .uri("/{alias}/_search", property.alias())
                .contentType(JSON)
                .body(jsonMapper.writeValueAsString(body))
                .retrieve()
                .body(String.class));
    }

    // ── 내부 ─────────────────────────────────────────────────────────────

    private void updateByQuery(Map<String, Object> query, String script, Map<String, Object> params) {
        Map<String, Object> body =
                Map.of("query", query, "script", Map.of("lang", "painless", "source", script, "params", params));
        byQuery("_update_by_query", body);
    }

    private void deleteByQuery(Map<String, Object> query) {
        byQuery("_delete_by_query", Map.of("query", query));
    }

    /** 동시 수정 충돌은 건너뛴다(conflicts=proceed) — 나중 이벤트가 PG 현재 상태로 다시 맞춘다 */
    private void byQuery(String api, Map<String, Object> body) {
        try {
            client.post()
                    .uri(
                            "/{alias}/{api}?conflicts=proceed&refresh={refresh}",
                            property.alias(),
                            api,
                            property.refreshOnWrite())
                    .contentType(JSON)
                    .body(jsonMapper.writeValueAsString(body))
                    .retrieve()
                    .toBodilessEntity();
        } catch (HttpClientErrorException e) {
            if (e.getStatusCode() != HttpStatus.NOT_FOUND) { // 색인이 아직 없으면 지울 것도 없다
                throw e;
            }
        }
    }

    private static Map<String, Object> metaFields(IndexedFile file) {
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("tenant_seq", file.tenantSeq());
        meta.put("drive_user_seq", file.driveUserSeq());
        meta.put("resource_seq", file.resourceSeq());
        meta.put("ancestor_seqs", ancestors(file.ancestorSeqs()));
        meta.put("name", file.name());
        meta.put("ext", file.ext());
        meta.put("content_type", file.contentType());
        meta.put("size", file.size());
        meta.put(
                "updated_at", file.updatedAt() == null ? null : file.updatedAt().toString());
        meta.put("version_number", file.versionNumber());
        meta.put("content_rev", file.contentRev());
        return meta;
    }

    private static Map<String, Object> withType(Map<String, Object> meta, String type) {
        Map<String, Object> doc = new LinkedHashMap<>(meta);
        doc.put("doc_type", type);
        return doc;
    }

    private static List<String> ancestors(List<Long> seqs) {
        return seqs.stream().map(String::valueOf).toList();
    }

    private void appendIndex(StringBuilder bulk, String id, Map<String, Object> doc) {
        bulk.append(jsonMapper.writeValueAsString(Map.of("index", Map.of("_index", property.alias(), "_id", id))))
                .append('\n');
        bulk.append(jsonMapper.writeValueAsString(doc)).append('\n');
    }

    private static String firstBulkError(JsonNode response) {
        for (JsonNode item : response.path("items")) {
            JsonNode error = item.path("index").path("error");
            if (!error.isMissingNode()) {
                return error.toString();
            }
        }
        return "unknown";
    }
}
