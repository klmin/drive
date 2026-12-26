package com.stowbase.content.docai.qa;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.stowbase.content.docai.extract.ExtractedText;
import com.stowbase.content.docai.extract.ExtractionException;
import com.stowbase.content.docai.extract.TextExtractor;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Random;
import java.util.TreeMap;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;
import tools.jackson.databind.json.JsonMapper;

/**
 * AI 묻기 적중률 시험 세트. 둘 중 하나로 잰다.
 * <ul>
 *   <li>{@link #load()} — 가상 회사의 업무 문서(docs.txt)와 질문·정답(questions.jsonl), 그리고 정답을 가리는 잡음 문서. 모두 지어낸 것이다</li>
 *   <li>{@link #loadPages} — 공개된 한국어 PDF 와 사람이 만든 질문(저장소에 두지 않고 내려받는다)</li>
 * </ul>
 */
record RetrievalEvalSet(List<Doc> docs, List<Question> questions) {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    /** 답이 없는 질문 */
    static final String NONE = "none";

    /** 답이 있는 쪽에서 글자가 거의 뽑히지 않는 질문 — 스캔본, 글꼴 정보가 깨진 PDF */
    static final String NO_TEXT = "no-text";

    /** 서로 다른 문서의 질문 둘을 이은 질문 */
    static final String PAIR = "pair";

    private static final int MIN_HANGUL = 50;

    /** 원본의 정답 쪽 번호가 실제 쪽과 어긋난 문서 — 첫 장이 빠져 있다 */
    private static final Map<String, Integer> PAGE_SHIFT = Map.of("0002", -1);

    /** @param domain 공개 PDF 의 분야. 지어낸 문서는 없다 */
    record Doc(String id, String name, String domain, ExtractedText content) {

        Doc(String id, String name, ExtractedText content) {
            this(id, name, null, content);
        }

        String text() {
            return content.text();
        }
    }

    /**
     * 답이 있는 자리 — 문장이나 쪽 가운데 하나.
     *
     * @param text 답이 적힌 문장의 일부. 그 문장이 든 청크를 가져와야 맞힌 것이다
     * @param page 답이 있는 쪽(1부터). 가져온 근거를 합쳐 그 쪽의 절반 이상을 담아야 맞힌 것이다
     */
    record Answer(String doc, String text, Integer page) {}

    /**
     * @param answers 모두 찾아야 하는 정답. 비면 답이 없는 질문
     * @param parts   이은 질문이면 잇기 전의 질문들
     */
    record Question(String id, String kind, String q, List<Answer> answers, List<String> parts) {

        Question {
            parts = parts == null ? List.of(q) : parts;
        }

        Question(String id, String kind, String q, List<Answer> answers) {
            this(id, kind, q, answers, null);
        }
    }

    static RetrievalEvalSet load() {
        var docs = Arrays.stream(read("docs.txt").split("(?m)^=== "))
                .filter(block -> !block.isBlank())
                .map(RetrievalEvalSet::doc)
                .toList();
        var questions = read("questions.jsonl")
                .lines()
                .filter(line -> !line.isBlank())
                .map(line -> JSON.readValue(line, Question.class))
                .toList();
        return new RetrievalEvalSet(docs, questions);
    }

    /** 쪽마다 0001.pdf·0001.json 이 든 문서 폴더(0001, 0002 …)들. 글자는 운영 추출기로 뽑는다 */
    static RetrievalEvalSet loadPages(Path root, TextExtractor extractor) {
        var docs = new ArrayList<Doc>();
        var questions = new TreeMap<String, Question>();
        for (Path dir : sorted(root, "*")) {
            List<PageMeta> pages = sorted(dir, "*.json").stream()
                    .map(file -> JSON.readValue(file.toFile(), PageMeta.class))
                    .toList();
            List<String> texts = sorted(dir, "*.pdf").parallelStream()
                    .map(file -> extract(extractor, file))
                    .toList();
            String id = dir.getFileName().toString();
            docs.add(new Doc(id, pages.getFirst().fileName(), pages.getFirst().domain(), join(texts)));
            pages.stream().flatMap(page -> page.testCases().stream()).forEach(c -> {
                if (c.page().isBlank()) { // 정답 쪽이 적히지 않은 질문
                    return;
                }
                int page = Integer.parseInt(c.page().strip()) + PAGE_SHIFT.getOrDefault(id, 0);
                String kind = hangul(texts.get(page - 1)) < MIN_HANGUL ? NO_TEXT : c.kind();
                questions.put(c.id(), new Question(c.id(), kind, c.question(), List.of(new Answer(id, null, page))));
            });
        }
        return new RetrievalEvalSet(docs, List.copyOf(questions.values()));
    }

    /**
     * 여러 문서를 함께 봐야 하는 질문 — 같은 분야의 다른 문서에 답이 있는 질문을 둘씩 잇는다. 질문마다 앞에 한 번, 뒤에 한 번쯤 나온다.
     * 글자가 안 뽑히는 쪽의 질문은 무엇을 가져와도 틀리므로 뺀다.
     */
    RetrievalEvalSet paired() {
        var domains = docs.stream().collect(Collectors.toMap(Doc::id, Doc::domain));
        var byDomain = questions.stream()
                .filter(q -> !NO_TEXT.equals(q.kind()))
                .collect(Collectors.groupingBy(
                        q -> domains.get(docOf(q)),
                        TreeMap::new,
                        Collectors.collectingAndThen(Collectors.toList(), RetrievalEvalSet::spread)));
        return new RetrievalEvalSet(
                docs,
                byDomain.values().stream().flatMap(RetrievalEvalSet::pairs).toList());
    }

    /** 이웃한 질문의 문서가 되도록 다르게 — 문서마다 하나씩 돌아가며 놓는다 */
    private static List<Question> spread(List<Question> questions) {
        var turns = new TreeMap<Integer, List<Question>>();
        var seen = new HashMap<String, Integer>();
        questions.forEach(q -> turns.computeIfAbsent(seen.merge(docOf(q), 1, Integer::sum), t -> new ArrayList<>())
                .add(q));
        return turns.values().stream().flatMap(List::stream).toList();
    }

    private static Stream<Question> pairs(List<Question> questions) {
        int size = questions.size();
        return IntStream.range(0, size).boxed().flatMap(i -> {
            var first = questions.get(i);
            return IntStream.range(1, size)
                    .mapToObj(step -> questions.get((i + step) % size))
                    .filter(q -> !docOf(q).equals(docOf(first)))
                    .limit(1)
                    .map(second -> new Question(
                            first.id() + "+" + second.id(),
                            PAIR,
                            first.q() + " 그리고 " + second.q(),
                            Stream.concat(first.answers().stream(), second.answers().stream())
                                    .toList(),
                            List.of(first.q(), second.q())));
        });
    }

    private static String docOf(Question question) {
        return question.answers().getFirst().doc();
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record PageMeta(
            String domain,
            @JsonProperty("file_name") String fileName,
            @JsonProperty("test_cases") List<TestCase> testCases) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record TestCase(
            @JsonProperty("qid") String id,
            String question,
            @JsonProperty("target_page_no") String page,
            @JsonProperty("context_type") String kind) {}

    private static ExtractedText join(List<String> pages) {
        var text = new StringBuilder();
        var starts = new ArrayList<Integer>();
        for (String page : pages) {
            starts.add(text.length());
            text.append(page).append('\n');
        }
        return new ExtractedText(text.toString(), starts, false);
    }

    private static String extract(TextExtractor extractor, Path pdf) {
        try {
            return extractor.extract(pdf, "pdf").text().strip();
        } catch (ExtractionException e) {
            throw new IllegalStateException(pdf.toString(), e);
        }
    }

    private static long hangul(String text) {
        return text.chars().filter(c -> c >= '가' && c <= '힣').count();
    }

    private static List<Path> sorted(Path dir, String glob) {
        try (var files = Files.newDirectoryStream(dir, glob)) {
            return StreamSupport.stream(files.spliterator(), false).sorted().toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** 질문과 같은 낱말(출장, 배포, 휴가, 장애 …)을 쓰지만 답은 없는 문서 — 문서가 적으면 무엇이든 상위에 들어 적중률이 부풀려진다 */
    static List<Doc> noise(int count) {
        String[] teams = {"영업1팀", "영업2팀", "플랫폼팀", "모바일팀", "디자인팀", "재무팀", "인사팀", "마케팅팀", "품질팀", "고객지원팀"};
        String[] work = {
            "신규 고객 제안서 초안을 썼다", "배포 점검표를 새로 정리했다", "출장 일정을 조율했다", "예산 사용 현황을 맞춰 봤다", "면접 후보자 서류를 검토했다",
            "검색 화면 시안을 고쳤다", "장애 대응 연습을 준비했다", "계약서 문구를 법무 자문에 넘겼다", "교육 자료를 번역했다", "백업 작업 기록을 확인했다",
            "휴가자 업무를 나눠 맡았다", "법인카드 전표를 모아 올렸다", "보안 점검 결과를 공유했다", "요금제 문의에 답했다", "저장 공간 사용량을 조사했다",
            "일본 고객 회의를 준비했다"
        };
        String[] issues = {"담당자 휴가로 일정이 밀렸다", "협력사 답변을 기다린다", "승인이 늦어 다음 주로 넘긴다", "특별한 문제는 없다", "로그인 문의가 몇 건 있었다"};
        var random = new Random(7);
        return IntStream.range(0, count)
                .mapToObj(i -> {
                    String team = teams[random.nextInt(teams.length)];
                    String week = (1 + random.nextInt(12)) + "월 " + (1 + random.nextInt(4)) + "주차";
                    var lines = new ArrayList<String>();
                    boolean minutes = i % 3 == 0;
                    lines.add(minutes ? team + " 주간 회의 메모 " + week : team + " 주간 업무 보고 " + week);
                    for (int n = 4 + random.nextInt(5); n > 0; n--) {
                        lines.add("- " + work[random.nextInt(work.length)] + ". "
                                + issues[random.nextInt(issues.length)] + ".");
                    }
                    lines.add("다음 주에는 " + work[random.nextInt(work.length)].replaceAll("다$", "던 일") + "을 이어서 한다.");
                    return new Doc("noise-" + i, lines.getFirst() + ".docx", plain(String.join("\n", lines)));
                })
                .toList();
    }

    private static Doc doc(String block) {
        String[] parts = block.split("\n", 2);
        String[] head = parts[0].split(" \\| ", 2);
        return new Doc(head[0].strip(), head[1].strip(), plain(parts[1].strip()));
    }

    private static ExtractedText plain(String text) {
        return ExtractedText.plain(text, false);
    }

    private static String read(String name) {
        try (InputStream in = RetrievalEvalSet.class.getResourceAsStream("/docai/retrieval/" + name)) {
            return new String(Objects.requireNonNull(in, name).readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
