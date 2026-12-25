package com.stowbase.content.docai.qa;

import com.stowbase.common.exception.ApiRuntimeException;
import com.stowbase.content.docai.config.DocumentAiProperty;
import com.stowbase.content.docai.exception.DocumentAiErrorCode;
import com.stowbase.content.docai.index.ChunkHit;
import com.stowbase.content.docai.index.Embedder;
import com.stowbase.content.docai.index.SearchIndex;
import com.stowbase.content.docai.index.SearchScope;
import com.stowbase.content.docai.llm.LlmUsage;
import com.stowbase.content.docai.qa.QuestionCondenser.Condensed;
import com.stowbase.content.docai.repository.DocumentRepository;
import com.stowbase.content.docai.tenant.DocumentAiTenantPolicy;
import com.stowbase.drive.partition.PartitionKey;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 드라이브에 묻기 — 요청자가 볼 수 있는 문서에서 근거를 찾아 답한다(document-ai.md §1 Q&A, ai-assistant.md §1).
 * <pre>
 * [후속 질문 재작성] → 공유 루트(PG) + 범위 → 하이브리드 검색(BM25 + kNN, 권한 필터) → 순위 결합(RRF) → PG 권한 재확인 → 근거 상위 k → LLM → 답변 + 출처
 * </pre>
 * 근거가 없으면 답변 LLM 을 부르지 않는다(비용·환각 방지).
 */
@Slf4j
@RequiredArgsConstructor
public class DocumentQaService {

    private static final int SNIPPET_CHARS = 240;
    private static final Pattern CITATION = Pattern.compile("\\[(\\d+)]");

    private final DocumentRepository documentRepository;
    private final Embedder embedder;
    private final SearchIndex searchIndex;
    private final DocumentAccessGuard accessGuard;
    private final QuestionCondenser condenser;
    private final DocumentAnswerer answerer;
    private final DocumentAiTenantPolicy tenantPolicy;
    private final DocumentAiProperty.Qa property;

    /** 단발 질문 — 범위·대화 없음 */
    public QaAnswer ask(int requestUserSeq, Integer tenantSeq, String question) {
        return ask(requestUserSeq, tenantSeq, QaQuery.of(question));
    }

    public QaAnswer ask(int requestUserSeq, Integer tenantSeq, QaQuery query) {
        return ask(requestUserSeq, tenantSeq, query, answerer);
    }

    /** 답변을 만들어지는 대로 {@code onText} 에 흘린다 — 근거가 없으면 흘리는 것 없이 끝난다 */
    public QaAnswer ask(int requestUserSeq, Integer tenantSeq, QaQuery query, Consumer<String> onText) {
        return ask(
                requestUserSeq,
                tenantSeq,
                query,
                (question, history, evidences) -> answerer.answer(question, history, evidences, onText));
    }

    private QaAnswer ask(int requestUserSeq, Integer tenantSeq, QaQuery query, DocumentAnswerer answerer) {
        requireEnabled(tenantSeq);
        String q = validQuestion(query.question());

        Set<Long> within = Set.of();
        if (!query.scope().isEmpty()) {
            // 범위는 대화를 만들 때 확인했지만, 그 사이 공유가 풀린 리소스는 뺀다 — 모두 빠지면 범위 밖에서 찾지 않는다
            within = accessGuard.viewable(requestUserSeq, query.scope()).stream()
                    .map(PartitionKey::resourceSeq)
                    .collect(Collectors.toUnmodifiableSet());
            if (within.isEmpty()) {
                return QaAnswer.scopeUnavailable(q);
            }
        }
        List<QaTurn> history = recent(query.history());
        Condensed search = query.searchQuestion() != null
                ? new Condensed(query.searchQuestion(), LlmUsage.NONE)
                : history.isEmpty() ? new Condensed(q, LlmUsage.NONE) : condense(requestUserSeq, q, history);

        List<ChunkHit> evidences = evidences(requestUserSeq, tenantSeq, search.question(), within);
        if (evidences.isEmpty()) {
            return QaAnswer.noSources(search.question(), search.usage());
        }
        List<Evidence> numbered = IntStream.range(0, evidences.size())
                .mapToObj(i -> new Evidence(
                        i + 1,
                        evidences.get(i).name(),
                        evidences.get(i).pageNo(),
                        evidences.get(i).content()))
                .toList();
        AnswerResult result;
        try {
            result = answerer.answer(q, history, numbered);
        } catch (RuntimeException e) {
            log.warn("[DocumentQa] answer failed userSeq={}", requestUserSeq, e);
            throw ApiRuntimeException.type(DocumentAiErrorCode.ANSWER_FAILED);
        }
        // 답변이 인용한 근거만 출처로 — 근거로 넘겼지만 쓰지 않은 파일('자료에 없음' 답변 포함)은 보이지 않는다. 번호는 답변의 [n] 그대로
        Set<Integer> cited = citations(result.answer());
        List<QaSource> sources = IntStream.range(0, evidences.size())
                .filter(i -> cited.contains(i + 1))
                .mapToObj(i -> source(i + 1, evidences.get(i)))
                .toList();
        return new QaAnswer(
                QaStatus.ANSWERED,
                result.answer(),
                result.model(),
                sources,
                search.question(),
                search.usage().plus(result.usage()));
    }

    public void requireEnabled(Integer tenantSeq) {
        if (!tenantPolicy.isEnabled(tenantSeq)) {
            throw ApiRuntimeException.type(DocumentAiErrorCode.TENANT_DISABLED);
        }
    }

    public String validQuestion(String question) {
        String q = question == null ? "" : question.strip();
        if (q.isEmpty() || q.length() > property.maxQuestionLength()) {
            throw ApiRuntimeException.type(DocumentAiErrorCode.QUESTION_INVALID);
        }
        return q;
    }

    public List<ChunkHit> evidences(int requestUserSeq, Integer tenantSeq, String question) {
        return evidences(requestUserSeq, tenantSeq, question, Set.of());
    }

    /**
     * 볼 수 있는 근거 청크 상위 k — 색인 필터로 거른 후보를 PG 권한으로 한 번 더 거르고, 한 파일은 maxChunksPerFile 개까지만 쓴다.
     * 파일 상한이 없으면 같은 낱말이 반복되는 큰 파일 하나가 두 검색 모두에 걸려(RRF 가산) 정답 파일을 근거에서 밀어낸다.
     *
     * @param within 범위 리소스 — 비면 제한 없음
     */
    public List<ChunkHit> evidences(int requestUserSeq, Integer tenantSeq, String question, Set<Long> within) {
        var scope = new SearchScope(tenantSeq, requestUserSeq, documentRepository.findSharedRoots(requestUserSeq))
                .narrowedTo(within);
        float[] vector = embedder.embed(List.of(question)).getFirst();
        List<ChunkHit> candidates = HybridRanker.fuse(
                property.candidates(),
                searchIndex.matchChunks(question, scope, property.candidates(), property.minTermMatchPercent()),
                searchIndex.nearestChunks(vector, scope, property.candidates(), property.minSimilarity()));
        Set<PartitionKey> viewable = accessGuard.viewable(
                requestUserSeq,
                candidates.stream().map(DocumentQaService::key).distinct().toList());
        Map<PartitionKey, Integer> perFile = new HashMap<>();
        List<ChunkHit> permitted = new ArrayList<>();
        for (ChunkHit hit : candidates) {
            PartitionKey key = key(hit);
            if (viewable.contains(key) && perFile.merge(key, 1, Integer::sum) <= property.maxChunksPerFile()) {
                permitted.add(hit);
                if (permitted.size() == property.evidences()) {
                    break;
                }
            }
        }
        return permitted;
    }

    /** 재작성이 실패해도 턴은 실패시키지 않는다 — 원문으로 검색한다 */
    private Condensed condense(int requestUserSeq, String question, List<QaTurn> history) {
        try {
            return condenser.condense(question, history);
        } catch (RuntimeException e) {
            log.warn(
                    "[DocumentQa] condense failed userSeq={}, searching with the original question", requestUserSeq, e);
            return new Condensed(question, LlmUsage.NONE);
        }
    }

    /** 최근 historyTurns 턴, 답변은 앞부분만·인용 번호는 뺀다(이전 턴의 [n] 이 이번 근거 번호와 섞이지 않게) */
    public List<QaTurn> recent(List<QaTurn> history) {
        return history.subList(Math.max(0, history.size() - property.historyTurns()), history.size()).stream()
                .map(t -> new QaTurn(
                        t.question(),
                        t.answer() == null
                                ? null
                                : truncate(
                                        CITATION.matcher(t.answer())
                                                .replaceAll("")
                                                .strip(),
                                        property.historyAnswerChars())))
                .toList();
    }

    static Set<Integer> citations(String answer) {
        return CITATION.matcher(answer)
                .results()
                .map(m -> Integer.parseInt(m.group(1)))
                .collect(Collectors.toSet());
    }

    private static String truncate(String text, int max) {
        return text.length() <= max ? text : text.substring(0, max) + "…";
    }

    private static PartitionKey key(ChunkHit hit) {
        return new PartitionKey(hit.driveUserSeq(), hit.resourceSeq());
    }

    private static QaSource source(int no, ChunkHit hit) {
        String flat = hit.content().replaceAll("\\s+", " ").strip();
        String snippet = flat.length() <= SNIPPET_CHARS ? flat : flat.substring(0, SNIPPET_CHARS) + "…";
        return new QaSource(no, hit.driveUserSeq(), hit.resourceSeq(), hit.name(), hit.pageNo(), snippet);
    }
}
