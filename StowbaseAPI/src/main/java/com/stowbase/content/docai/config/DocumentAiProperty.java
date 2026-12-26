package com.stowbase.content.docai.config;

import java.time.Duration;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.util.unit.DataSize;

/**
 * 문서 AI 설정(stowbase.document.*, docs/design/document-ai.md §5). 기본값이 설계 확정값이다.
 */
@ConfigurationProperties("stowbase.document")
public record DocumentAiProperty(
        @DefaultValue Worker worker,
        @DefaultValue Extract extract,
        @DefaultValue Ocr ocr,
        @DefaultValue Chunk chunk,
        @DefaultValue Embedding embedding,
        @DefaultValue Index index,
        @DefaultValue Topic topic,
        @DefaultValue Summary summary,
        @DefaultValue Qa qa,
        @DefaultValue Assistant assistant,
        @DefaultValue Similar similar,
        @DefaultValue Label label,
        @DefaultValue Search search,
        @DefaultValue Compare compare) {

    /**
     * 워커(컨슈머) — 같은 이미지로 워커 Deployment 를 따로 띄울 때 WAS 는 enabled=false(이벤트는 쌓고 처리는 안 함).
     *
     * @param metadataConcurrency 메타 갱신기 동시성 — 삭제 반영이 늦으면 보안 문제라 추출과 따로 둔다
     */
    public record Worker(
            @DefaultValue("true") boolean enabled,
            @DefaultValue("2") int extractConcurrency,
            @DefaultValue("4") int indexConcurrency,
            @DefaultValue("2") int metadataConcurrency) {}

    /**
     * 본문 추출(Tika, in-process). 상한을 넘으면 실패가 아니라 상태(TOO_LARGE)·잘림(truncated)으로 남긴다.
     *
     * @param writeLimit 추출 글자 수 상한 — 넘으면 거기까지만 저장
     * @param timeout    파일당 추출 시간 상한
     */
    public record Extract(
            @DefaultValue("50MB") DataSize maxFileSize,
            @DefaultValue("2000000") int writeLimit,
            @DefaultValue("60s") Duration timeout,

            @DefaultValue({"pdf", "docx", "doc", "pptx", "ppt", "xlsx", "xls", "hwp", "hwpx", "txt", "md", "csv", "html"
            })
            Set<String> supportedExt) {
        public Extract {
            supportedExt =
                    supportedExt.stream().map(e -> e.toLowerCase(Locale.ROOT)).collect(Collectors.toUnmodifiableSet());
        }

        public boolean supports(String ext) {
            return ext != null && supportedExt.contains(ext.toLowerCase(Locale.ROOT));
        }
    }

    /**
     * 그림 속 글자 읽기(tesseract, docs/design/ocr.md) — 이미지와 글자가 없는 PDF. 명령이나 언어 팩이 없는 서버면 쓰지 않는다.
     *
     * @param languages     tesseract 언어(+ 로 여럿) — 언어 팩이 모두 있어야 한다
     * @param maxPages      앞에서부터 읽는 쪽 수 상한 — 넘으면 잘림(truncated)
     * @param maxEdge       쪽 그림의 긴 변 픽셀 — A4 를 약 200dpi 로 그린 크기
     * @param timeout       파일당 읽기 시간 상한(그림으로 푸는 시간 포함)
     * @param renderTimeout 쪽 그림으로 푸는 시간 상한
     * @param renderMaxHeap 쪽 그림으로 푸는 프로세스의 힙
     * @param maxPixels     풀어서 볼 이미지의 픽셀 수 상한
     * @param minConfidence 이보다 확신이 낮은 낱말은 버린다(0~100). 올리면 바르게 읽은 번호부터 빠진다(측정: docs/design/ocr.md)
     * @param maxMemory     tesseract 프로세스 하나의 주소 공간 상한
     * @param concurrency   한 서버에서 동시에 읽는 파일 수 — 파일 하나가 CPU 하나를 계속 쓴다
     * @param pollInterval  대기열이 비었을 때 다시 볼 때까지
     */
    public record Ocr(
            @DefaultValue("true") boolean enabled,
            @DefaultValue("tesseract") String command,
            @DefaultValue("kor+eng") String languages,
            @DefaultValue("30") int maxPages,
            @DefaultValue("2400") int maxEdge,
            @DefaultValue("5m") Duration timeout,
            @DefaultValue("2m") Duration renderTimeout,
            @DefaultValue("512MB") DataSize renderMaxHeap,
            @DefaultValue("50000000") long maxPixels,
            @DefaultValue("30") int minConfidence,
            @DefaultValue("1GB") DataSize maxMemory,
            @DefaultValue("1") int concurrency,
            @DefaultValue("2s") Duration pollInterval) {}

    public record Chunk(
            @DefaultValue("800") int sizeTokens,
            @DefaultValue("100") int overlapTokens) {}

    /**
     * 임베딩.
     *
     * @param provider   openai = Spring AI EmbeddingModel(OPENAI_API_KEY), hash = 외부 호출 없는 로컬 해시 임베딩(개발·부하 측정 전용, 의미 검색 품질 없음),
     *                   none = 미설정(본문 추출·키워드 검색·민감정보 탐지만 돌고 요약·의미 검색·Q&A 는 없다)
     * @param model      색인 상태(embedding_model)에 남길 모델 이름 — 바뀌면 재임베딩 대상
     * @param dimensions 벡터 차원(색인 매핑과 같아야 한다)
     * @param batchSize  한 번 호출에 보내는 청크 수
     */
    public record Embedding(
            @DefaultValue("none") String provider,
            @DefaultValue("text-embedding-3-small") String model,
            @DefaultValue("1536") int dimensions,
            @DefaultValue("64") int batchSize) {
        public boolean isHash() {
            return "hash".equalsIgnoreCase(provider);
        }

        public boolean isOpenAi() {
            return "openai".equalsIgnoreCase(provider);
        }

        /** LLM·임베딩을 쓰는 기능(요약·유사 문서·Q&A·어시스턴트)이 있는 서버인가 — {@link ConditionalOnDocumentLlm} 과 같은 판정 */
        public boolean isConfigured() {
            return !provider.isBlank() && !"none".equalsIgnoreCase(provider.strip());
        }
    }

    /**
     * 검색 색인(OpenSearch).
     *
     * @param alias        읽기·쓰기 alias — 매핑 변경은 새 인덱스 생성 → PG 에서 재색인 → alias 교체
     * @param name         alias 가 가리킬 현재 인덱스
     * @param analyzer     auto = nori 플러그인이 있으면 nori, 없으면 cjk(바이그램). nori·cjk 로 고정할 수도 있다
     */
    public record Index(
            @DefaultValue("http://localhost:9200") String url,
            String username,
            String password,
            @DefaultValue("stowbase-docs") String alias,
            @DefaultValue("stowbase-docs-v1") String name,
            @DefaultValue("1") int shards,
            @DefaultValue("0") int replicas,
            @DefaultValue("auto") String analyzer,
            @DefaultValue("5s") Duration connectTimeout,
            @DefaultValue("30s") Duration readTimeout,
            @DefaultValue("false") boolean refreshOnWrite) {}

    /**
     * 토픽 생성(KafkaAdmin) 값과 재시도.
     *
     * @param retryAttempts     컨슈머 재시도 횟수(지수 백오프) — 넘으면 DLQ
     * @param dlqRetention      DLQ 보관 기간. 원인 확인용일 뿐 복구는 백필(PG 상태)로 하므로 길 필요가 없다
     * @param dlqRetentionBytes DLQ 파티션당 용량 상한 — 장애 폭주(예외 헤더 포함) 때 디스크를 지킨다
     */
    public record Topic(
            @DefaultValue("6") int partitions,
            @DefaultValue("1") short replicas,
            @DefaultValue("5") int retryAttempts,
            @DefaultValue("1s") Duration retryInitialInterval,
            @DefaultValue("60s") Duration retryMaxInterval,
            @DefaultValue("3d") Duration dlqRetention,
            @DefaultValue("256MB") DataSize dlqRetentionBytes) {}

    /**
     * 요약(설계 §5 의 stowbase.ai.summary — 문서 AI 설정 한 곳에 모으려고 stowbase.document.summary 로 둔다).
     *
     * @param maxInputTokens  한 번에 LLM 에 넣는 본문 토큰 상한 — 넘으면 묶음별 요약 후 합친다(map-reduce)
     * @param maxOutputTokens 요약 응답 토큰 상한
     */
    public record Summary(
            @DefaultValue("100000") int maxInputTokens,
            @DefaultValue("1000") int maxOutputTokens) {}

    /**
     * 질의응답 — 하이브리드 검색(BM25 + kNN, 순위 결합) → 권한 재확인 → 근거 청크 → LLM.
     *
     * @param candidates        검색 방식별로 가져오는 청크 수(결합 전)
     * @param evidences         답변 프롬프트에 넣는 근거 청크 수
     * @param maxChunksPerFile  근거 중 한 파일에서 쓰는 청크 수 상한 — 큰 파일 하나가 근거를 다 차지하지 않게
     * @param minSimilarity     벡터(kNN) 후보로 인정하는 코사인 유사도 하한 — kNN 은 관련 없어도 가장 가까운 것을 돌려주므로,
     *                          이 아래는 버려야 '근거 없음'(LLM 호출 생략)이 성립한다. 0.2 는 text-embedding-3-small 실측값
     *                          (관련 질문 최저 0.20, 무관 질문 0.16~0.37 — 겹치는 구간은 LLM 이 '자료에 없음'으로 거른다)
     * @param minTermMatchPercent 키워드(BM25) 후보가 포함해야 하는 질문 낱말 비율(%) — 낱말이 2개 이하면 모두.
     *                          흔한 낱말 하나('일정')만 겹친 문서가 근거가 되지 않게. 33 이하면 낱말 3개 질문이 하나만 겹쳐도 통과한다
     * @param maxQuestionLength 질문 글자 수 상한
     * @param maxOutputTokens   답변 토큰 상한
     * @param historyTurns      후속 질문 재작성·답변 맥락에 넣는 최근 턴 수
     * @param historyAnswerChars 맥락에 넣는 앞선 답변의 앞부분 글자 수 — 턴이 쌓여도 입력 토큰이 늘지 않게
     * @param condenseMaxOutputTokens 후속 질문 재작성 출력 토큰 상한(질문 한 줄)
     */
    public record Qa(
            @DefaultValue("30") int candidates,
            @DefaultValue("6") int evidences,
            @DefaultValue("4") int maxChunksPerFile,
            @DefaultValue("0.2") double minSimilarity,
            @DefaultValue("40") int minTermMatchPercent,
            @DefaultValue("1000") int maxQuestionLength,
            @DefaultValue("1000") int maxOutputTokens,
            @DefaultValue("3") int historyTurns,
            @DefaultValue("600") int historyAnswerChars,
            @DefaultValue("200") int condenseMaxOutputTokens) {}

    /**
     * AI 어시스턴트 대화(docs/design/ai-assistant.md) — 저장된 대화 위의 Q&A.
     *
     * @param maxScopeResources 대화 범위로 고를 수 있는 리소스 수 상한
     * @param maxTurns          대화 하나의 턴 상한 — 넘으면 새 대화로(맥락은 최근 qa.history-turns 턴만 쓰지만 목록·저장이 끝없이 늘지 않게)
     * @param retention         마지막 턴 뒤 이만큼 지난 대화는 지운다 — 답변에 문서 내용이 담긴다
     * @param search            자연어 검색(찾기)
     */
    public record Assistant(
            @DefaultValue("20") int maxScopeResources,
            @DefaultValue("50") int maxTurns,
            @DefaultValue("90d") Duration retention,
            @DefaultValue Search search) {

        /**
         * 자연어 검색(docs/design/ai-assistant-nl-search.md) — 켜면 질문마다 라우터(LLM)가 찾기/묻기를 고른다. 끄면 모든 질문이 묻기(A 단계 그대로).
         *
         * @param enabled               단계적으로 켠다(평가 세트로 정확도를 확인한 뒤)
         * @param routerModel           라우터 모델 — 비면 Q&A 와 같은 모델(추론 강도도 Q&A 설정)
         * @param routerReasoningEffort routerModel 의 추론 강도 — gpt-4.x 는 비우고 gpt-5.x 는 none(Q&A 설정을 물려받지 않는다)
         * @param routerMaxOutputTokens 라우터 출력 토큰 상한(도구 인자 한 벌)
         * @param results               찾기 결과 첫 페이지 크기 — 더 보려면 검색 화면으로
         * @param maxOwners             소유자 이름이 여러 사용자와 맞을 때 함께 검색하는 수(동명이인)
         */
        public record Search(
                @DefaultValue("false") boolean enabled,
                String routerModel,
                String routerReasoningEffort,
                @DefaultValue("300") int routerMaxOutputTokens,
                @DefaultValue("20") int results,
                @DefaultValue("5") int maxOwners) {}
    }

    /**
     * 유사 문서 — 파일 대표 벡터(청크 평균) kNN → 권한 재확인 → 상위 size.
     *
     * @param size          보여 주는 파일 수
     * @param candidates    kNN 으로 가져오는 파일 수(권한 재확인 전) — 색인 필터를 통과했어도 PG 에서 빠지는 몫
     * @param minSimilarity 이보다 덜 비슷하면 보이지 않는다(코사인). 0.45 는 text-embedding-3-small 실측값
     *                      (같은 주제 쌍 0.47~0.82, 다른 주제 쌍 최고 0.45) — 모델을 바꾸면 다시 잰다
     */
    public record Similar(
            @DefaultValue("5") int size,
            @DefaultValue("20") int candidates,
            @DefaultValue("0.45") double minSimilarity) {}

    /**
     * 자동 분류·태그(docs/design/auto-tag.md).
     *
     * @param maxOutputTokens 분류 응답 토큰 상한 — 답은 수십 토큰이지만 추론 토큰도 여기 든다
     * @param concurrency     분류 컨슈머 수 — 백필이 사용자의 요약·Q&A 와 LLM 요청 한도를 다투지 않게 작게 둔다
     */
    public record Label(
            @DefaultValue("1000") int maxOutputTokens,
            @DefaultValue("1") int concurrency) {}

    /**
     * 전체 검색 전환 — 켜면 기존 검색(이름)에 본문이 맞은 파일을 더하고 하이라이트를 준다. 끄면 기존 DB 검색 그대로.
     *
     * @param maxFiles 본문 매치로 더하는 파일 수 상한(점수 순)
     */
    public record Search(
            @DefaultValue("false") boolean enabled,
            @DefaultValue("200") int maxFiles) {}

    /**
     * 버전 비교 — 파일 크기·글자 수·시간 상한은 {@link Extract} 를 따른다.
     *
     * @param concurrency  한 서버에서 동시에 비교하는 수
     * @param queueTimeout 자리가 날 때까지 기다리는 시간. 넘으면 429
     * @param maxChanges   돌려주는 바뀐 곳 수 상한
     * @param maxChars     돌려주는 글자 수 상한
     */
    public record Compare(
            @DefaultValue("2") int concurrency,
            @DefaultValue("5s") Duration queueTimeout,
            @DefaultValue("500") int maxChanges,
            @DefaultValue("200000") int maxChars) {}
}
