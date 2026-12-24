package com.stowbase.content.pii.measure;

import com.stowbase.content.docai.extract.Chunker;
import com.stowbase.content.docai.extract.ExtractedText;
import com.stowbase.content.pii.detect.PiiDetector;
import com.stowbase.content.pii.detect.PiiReport;
import com.stowbase.content.pii.detect.TextSegment;
import com.stowbase.content.pii.measure.PiiCorpus.Expect;
import com.stowbase.content.pii.measure.PiiCorpus.Scenario;
import com.stowbase.drive.resource.insight.PiiType;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

/**
 * 민감정보 탐지기 측정 — 정확도(합성 말뭉치), 파일 등급(LOW 기준), 처리 속도. 결과는 build/reports/pii-measure.md.
 * <pre>PII_MEASURE=1 ./gradlew test --tests '*PiiDetectionMeasurement'</pre>
 * 평소 테스트에서는 돌지 않는다(수십 초). 회귀 기준은 {@code PiiCorpusRegressionTest} 가 맡는다.
 */
@EnabledIfEnvironmentVariable(named = "PII_MEASURE", matches = "1")
class PiiDetectionMeasurement {

    private static final int SAMPLES = 5_000;
    private static final long SEED = 20261213L;
    private static final int THROUGHPUT_MB = 20;

    private final PiiDetector detector = PiiDetector.standard();
    private final StringBuilder out = new StringBuilder();

    @Test
    void measure() throws IOException {
        accuracy();
        fileLevel();
        throughput();
        Path report = Path.of("build/reports/pii-measure.md");
        Files.createDirectories(report.getParent());
        Files.writeString(report, out, StandardCharsets.UTF_8);
        System.out.println(out);
    }

    private void accuracy() {
        out.append("## 정확도 (시나리오마다 ")
                .append(SAMPLES)
                .append("문장, 시드 ")
                .append(SEED)
                .append(")\n\n")
                .append("| 시나리오 | 기대 | 잡힌 비율 | 잡힌 유형 |\n|---|---|---|---|\n");
        for (Scenario s : PiiCorpus.scenarios()) {
            Random r = new Random(SEED ^ s.name().hashCode());
            Map<PiiType, Integer> types = new EnumMap<>(PiiType.class);
            int hit = 0;
            for (int i = 0; i < SAMPLES; i++) {
                var counts =
                        detect(PiiCorpus.inSentence(r, s.generator().apply(r))).counts();
                boolean ok = s.expect() == Expect.TRAP ? !counts.isEmpty() : counts.containsKey(s.type());
                if (ok) {
                    hit++;
                }
                counts.keySet().forEach(t -> types.merge(t, 1, Integer::sum));
            }
            out.append("| ")
                    .append(s.name())
                    .append(" | ")
                    .append(label(s.expect()))
                    .append(" | ")
                    .append(percent(hit, SAMPLES))
                    .append(" | ")
                    .append(types.entrySet().stream()
                            .map(e -> e.getKey() + " " + percent(e.getValue(), SAMPLES))
                            .collect(Collectors.joining(", ")))
                    .append(" |\n");
        }
        out.append('\n');
    }

    /**
     * 파일 등급 — LOW 유형(휴대전화·이메일) 건수가 기준 이상이면 LOW. 같은 사람 서명이 반복되는 메일 스레드와
     * 서로 다른 사람이 줄마다 있는 연락처 명단을 기준별로 가른다.
     */
    private void fileLevel() {
        int[] thresholds = {10, 20, 30, 50};
        out.append("## 파일 등급 — LOW 기준별 LOW 판정 비율 (각 1,000파일)\n\n| 파일 | LOW 건수 | ")
                .append(Arrays.stream(thresholds).mapToObj(t -> "기준 " + t).collect(Collectors.joining(" | ")))
                .append(" |\n|---|---|")
                .append("---|".repeat(thresholds.length))
                .append('\n');
        record Kind(String name, int minUnits, int maxUnits, boolean distinct) {}
        List<Kind> kinds = List.of(
                new Kind("서명 1개(휴대전화+이메일)", 1, 1, true),
                new Kind("메일 스레드: 같은 3명 서명이 답장마다 반복(답장 2~30개)", 2, 30, false),
                new Kind("참석자 이메일 목록(5~30명)", 5, 30, true),
                new Kind("연락처 명단(10~300명, 휴대전화+이메일)", 10, 300, true));
        Random r = new Random(SEED);
        for (Kind k : kinds) {
            int[] lowAt = new int[thresholds.length];
            int minCount = Integer.MAX_VALUE;
            int maxCount = 0;
            for (int f = 0; f < 1_000; f++) {
                int units = k.minUnits() + r.nextInt(k.maxUnits() - k.minUnits() + 1);
                String text = fileText(r, k.name(), units, k.distinct());
                PiiReport report = detectDocument(text);
                int low = report.counts().getOrDefault(PiiType.PHONE, 0)
                        + report.counts().getOrDefault(PiiType.EMAIL, 0);
                minCount = Math.min(minCount, low);
                maxCount = Math.max(maxCount, low);
                for (int i = 0; i < thresholds.length; i++) {
                    if (report.level(thresholds[i]).name().equals("LOW")) {
                        lowAt[i]++;
                    }
                }
            }
            out.append("| ")
                    .append(k.name())
                    .append(" | ")
                    .append(minCount)
                    .append("~")
                    .append(maxCount)
                    .append(" | ")
                    .append(Arrays.stream(lowAt)
                            .mapToObj(n -> percent(n, 1_000))
                            .collect(Collectors.joining(" | ")))
                    .append(" |\n");
        }
        out.append('\n');
    }

    private static String fileText(Random r, String kind, int units, boolean distinct) {
        StringBuilder b = new StringBuilder();
        if (kind.startsWith("서명")) {
            return "안녕하세요. 자료 공유드립니다.\n\n" + PiiCorpus.name(r) + " 드림\n" + PiiCorpus.phone(r) + "\nuser"
                    + r.nextInt(99_999) + "@corp.co.kr\n";
        }
        if (kind.startsWith("메일 스레드")) {
            List<String> signatures = new ArrayList<>();
            for (int i = 0; i < 3; i++) {
                signatures.add(PiiCorpus.name(r) + " 드림\n" + PiiCorpus.phone(r) + "\nuser" + r.nextInt(99_999)
                        + "@corp.co.kr\n");
            }
            for (int i = 0; i < units; i++) {
                b.append("> 검토 후 회신 바랍니다. 일정은 추후 공지하겠습니다.\n\n")
                        .append(signatures.get(i % 3))
                        .append('\n');
            }
            return b.toString();
        }
        if (kind.startsWith("참석자")) {
            b.append("회의 참석자\n");
            for (int i = 0; i < units; i++) {
                b.append(PiiCorpus.name(r))
                        .append(" <user")
                        .append(r.nextInt(99_999))
                        .append("@corp.co.kr>\n");
            }
            return b.toString();
        }
        b.append("이름\t휴대전화\t이메일\t부서\n");
        for (int i = 0; i < units; i++) {
            b.append(PiiCorpus.name(r))
                    .append('\t')
                    .append("010-")
                    .append(PiiCorpus.digits(r, 4))
                    .append('-')
                    .append(PiiCorpus.digits(r, 4))
                    .append('\t')
                    .append("user")
                    .append(r.nextInt(99_999))
                    .append("@corp.co.kr\t영업")
                    .append(r.nextInt(9))
                    .append("팀\n");
        }
        return b.toString();
    }

    /** 실제 청크(800토큰, 겹침 100)로 나눠 탐지기에 넣는다 — 서비스와 같은 경로 */
    private void throughput() {
        out.append("## 처리 속도 (")
                .append(THROUGHPUT_MB)
                .append("MB 문서, 청크 800토큰·겹침 100, 예열 2회 뒤 5회 중앙값, 단일 스레드)\n\n")
                .append("| 본문 | 청크 수 | 청크 나누기 | 탐지 | 탐지 처리량 |\n|---|---|---|---|---|\n");
        Random r = new Random(SEED);
        throughputOf("문장 위주(500자마다 개인정보·함정 한 문장)", prose(r), 5);
        String table = table(r);
        throughputOf("숫자 위주(표: 날짜·금액·코드·전화)", table, 5);
        throughputOf("숫자 위주, 추출 상한(200만 자)까지", table.substring(0, 2_000_000), 5);
        out.append('\n');
    }

    private void throughputOf(String name, String text, int runs) {
        Chunker chunker = new Chunker(800, 100);
        var extracted = ExtractedText.plain(text, false);
        long[] chunkNs = new long[runs];
        long[] detectNs = new long[runs];
        int chunkCount = 0;
        for (int i = -2; i < runs; i++) {
            long t0 = System.nanoTime();
            var segments = chunker.split(extracted).stream()
                    .map(c -> new TextSegment(c.charStart(), c.content(), c.pageNo()))
                    .toList();
            long t1 = System.nanoTime();
            detector.detect(segments);
            long t2 = System.nanoTime();
            if (i >= 0) {
                chunkNs[i] = t1 - t0;
                detectNs[i] = t2 - t1;
            }
            chunkCount = segments.size();
        }
        double mb = text.getBytes(StandardCharsets.UTF_8).length / 1_048_576.0;
        long detect = median(detectNs);
        out.append("| ")
                .append(name)
                .append(" | ")
                .append(chunkCount)
                .append(" | ")
                .append(median(chunkNs) / 1_000_000)
                .append("ms | ")
                .append(detect / 1_000_000)
                .append("ms | ")
                .append(String.format("%.1f MB/s", mb / (detect / 1e9)))
                .append(" |\n");
    }

    private static String prose(Random r) {
        List<Scenario> scenarios = PiiCorpus.scenarios();
        StringBuilder b = new StringBuilder(THROUGHPUT_MB * 400_000);
        String paragraph = "이번 분기 사업 계획과 예산 집행 현황을 공유드립니다. 세부 일정은 담당 부서와 협의하여 확정할 예정이며, "
                + "변경 사항이 있으면 다시 안내하겠습니다. 첨부 자료를 검토하시고 의견이 있으면 회신 부탁드립니다. ";
        while (b.length() * 3L < THROUGHPUT_MB * 1_048_576L) { // 한글 UTF-8 3바이트
            b.append(paragraph).append(paragraph).append(paragraph.substring(0, 80));
            Scenario s = scenarios.get(r.nextInt(scenarios.size()));
            b.append(s.generator().apply(r)).append(".\n\n");
        }
        return b.toString();
    }

    private static String table(Random r) {
        StringBuilder b = new StringBuilder();
        while (b.length() < THROUGHPUT_MB * 1_048_576L) {
            b.append(PiiCorpus.date(r))
                    .append('\t')
                    .append(String.format("%,d", r.nextInt(100_000_000)))
                    .append('\t')
                    .append(PiiCorpus.digits(r, 13))
                    .append('\t')
                    .append(PiiCorpus.landline(r))
                    .append('\t')
                    .append(PiiCorpus.digits(r, 4))
                    .append('-')
                    .append(PiiCorpus.digits(r, 4))
                    .append('\t')
                    .append(r.nextInt(1000))
                    .append('\n');
        }
        return b.toString();
    }

    private PiiReport detect(String text) {
        return detector.detect(List.of(new TextSegment(0, text, 1)));
    }

    private PiiReport detectDocument(String text) {
        var segments = new Chunker(800, 100)
                .split(ExtractedText.plain(text, false)).stream()
                        .map(c -> new TextSegment(c.charStart(), c.content(), c.pageNo()))
                        .toList();
        return detector.detect(segments);
    }

    private static long median(long[] values) {
        long[] sorted = values.clone();
        Arrays.sort(sorted);
        return sorted[sorted.length / 2];
    }

    private static String percent(int n, int total) {
        return String.format("%.2f%%", 100.0 * n / total);
    }

    private static String label(Expect e) {
        return switch (e) {
            case DETECT -> "잡아야 함";
            case MISS_BY_DESIGN -> "규칙상 놓침";
            case TRAP -> "함정";
        };
    }
}
