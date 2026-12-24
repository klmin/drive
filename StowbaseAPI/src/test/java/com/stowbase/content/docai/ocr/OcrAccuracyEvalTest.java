package com.stowbase.content.docai.ocr;

import static java.util.stream.Collectors.groupingBy;
import static java.util.stream.Collectors.toList;
import static org.assertj.core.api.Assertions.assertThat;

import com.stowbase.content.docai.ocr.ScanSimulator.Condition;
import java.awt.Font;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.ToDoubleFunction;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.io.TempDir;

/**
 * OCR 정확도 측정 — 정답을 아는 글을 스캔본처럼 망가뜨려({@link ScanSimulator}) 운영과 같은 추출기로 읽는다.
 * 손으로 돌린다(CI 제외, 몇 분):
 * <pre>
 *   ./gradlew ocrAccuracyEval [-Docr.eval.command=tesseract 경로] [-Docr.eval.fonts=나눔 글꼴 폴더]
 * </pre>
 * 결과는 build/reports/ocr-eval/accuracy.md. 합성 문서라 실제 스캔본의 얼룩·접힘·그림자·도장은 재지 못한다.
 */
@Tag("ocr-eval")
@EnabledIfSystemProperty(named = "ocr.eval", matches = "true")
class OcrAccuracyEvalTest {

    private static final int PARALLELISM = 3;
    private static final double CLEAN_WORD_TARGET = 0.95;

    /** @param keys 검색·민감정보 검사에 쓰여 한 글자도 틀리면 안 되는 값 */
    private record Document(String kind, List<String> lines, List<String> keys) {}

    private record Result(
            String condition,
            String kind,
            double charError,
            double words,
            List<String> keysFound,
            int keys,
            long millis) {}

    private static final Condition CLEAN = Condition.clean("원본(200dpi)");

    private static final List<Condition> CONDITIONS = List.of(
            CLEAN,
            Condition.clean("기울기 1도").tilted(1),
            Condition.clean("기울기 3도").tilted(3),
            Condition.clean("기울기 5도").tilted(5),
            Condition.clean("흐림 약").blurred(1),
            Condition.clean("흐림 중").blurred(2),
            Condition.clean("흐림 강").blurred(3),
            Condition.clean("잡음 약").noisy(20),
            Condition.clean("잡음 강").noisy(60),
            Condition.clean("150dpi").at(150),
            Condition.clean("100dpi").at(100),
            Condition.clean("75dpi").at(75),
            Condition.clean("보통 스캔(1도·약한 흐림·잡음·150dpi)")
                    .tilted(1)
                    .blurred(0.7)
                    .noisy(12)
                    .at(150)
                    .compressed(0.6f),
            Condition.clean("나쁜 스캔(3도·흐림·잡음·100dpi)")
                    .tilted(3)
                    .blurred(1.2)
                    .noisy(25)
                    .at(100)
                    .compressed(0.4f));

    private static final List<Document> DOCUMENTS = List.of(
            new Document(
                    "한국어 본문",
                    List.of(
                            "문서 관리 시스템 공급 계약서",
                            "제1조 본 계약은 갑이 을에게 문서 관리 시스템을 공급하고",
                            "을이 그 대가를 지급하는 데 필요한 사항을 정한다.",
                            "제2조 계약 기간은 2026년 1월 1일부터 12월 31일까지로 하며",
                            "어느 한쪽이 만료 한 달 전까지 서면으로 해지를 알리지 않으면",
                            "같은 조건으로 일 년씩 자동으로 연장된다.",
                            "제3조 갑은 장애 신고를 받은 때부터 네 시간 안에 조치를 시작하고",
                            "처리 결과를 담당자에게 전자우편으로 보고하여야 한다.",
                            "제4조 양쪽은 업무를 하며 알게 된 상대방의 영업 비밀을",
                            "계약이 끝난 뒤에도 삼 년 동안 다른 사람에게 알려서는 안 된다.",
                            "제5조 이 계약에서 정하지 않은 내용은 관련 법령과 관례를 따른다."),
                    List.of("2026년")),
            new Document(
                    "번호가 많은 양식",
                    List.of(
                            "입사 지원자 인적 사항 확인서",
                            "성명 홍길동",
                            "주민등록번호 900101-1234567",
                            "휴대전화 010-2345-6789",
                            "전자우편 gildong.hong@example.com",
                            "사업자등록번호 123-45-67890",
                            "카드번호 4111-1111-1111-1111",
                            "계좌번호 110-234-567890",
                            "희망 연봉 48,500,000원",
                            "접수일 2026-12-24",
                            "문서번호 HR-2026-00317"),
                    List.of(
                            "900101-1234567",
                            "010-2345-6789",
                            "gildong.hong@example.com",
                            "123-45-67890",
                            "4111-1111-1111-1111",
                            "110-234-567890",
                            "48,500,000",
                            "2026-12-24",
                            "HR-2026-00317")),
            new Document(
                    "한국어·영어 섞임",
                    List.of(
                            "주간 개발 회의록",
                            "이번 주에는 Kafka 기반 비동기 처리 구조를 점검하였다.",
                            "Redis 캐시 만료 시간은 30분으로 유지하기로 결정했다.",
                            "Spring Boot 버전을 올린 뒤 응답 시간이 줄어들었다.",
                            "다음 배포 전에 Security 설정을 다시 검토한다.",
                            "Storage 용량 알림은 Email 과 화면에 함께 표시한다.",
                            "담당자는 Backend 팀과 Frontend 팀에서 한 명씩 정한다.",
                            "Budget 승인은 12월 셋째 주까지 끝낸다."),
                    List.of("Kafka", "Redis", "Spring", "Security", "Storage", "Email", "Backend", "Budget")),
            new Document(
                    "영어 본문",
                    List.of(
                            "Quarterly Storage Usage Report",
                            "This report summarizes the storage usage of every tenant",
                            "during the fourth quarter of 2026 and lists the actions",
                            "that administrators should take before the next renewal.",
                            "Total usage grew by 18 percent compared with last quarter.",
                            "Three tenants exceeded their quota and received a warning.",
                            "Please review the retention policy and remove old versions",
                            "that are no longer required by your legal department.",
                            "Contact support@example.com if you have any questions."),
                    List.of("2026", "support@example.com")));

    @TempDir
    Path dir;

    @Test
    void 조건별_정확도를_잰다() throws Exception {
        String command = System.getProperty("ocr.eval.command", "tesseract");
        var extractor = new OcrTextExtractor(OcrFixtures.property(command, 5, Duration.ofMinutes(5)), 100_000);
        assertThat(extractor.supports("pdf"))
                .as("tesseract(kor, eng): " + command)
                .isTrue();
        List<Font> fonts = List.of(font("NanumGothic", 11), font("NanumMyeongjo", 11));

        List<Result> results = new ArrayList<>();
        try (var pool = Executors.newFixedThreadPool(PARALLELISM)) {
            List<Future<Result>> futures = new ArrayList<>();
            for (Condition condition : CONDITIONS) {
                for (Document document : DOCUMENTS) {
                    for (Font font : fonts) {
                        futures.add(pool.submit(() -> read(extractor, document, font, condition)));
                    }
                }
            }
            for (Future<Result> future : futures) {
                results.add(future.get());
            }
        }

        Path report = Path.of("build/reports/ocr-eval/accuracy.md");
        Files.createDirectories(report.getParent());
        Files.writeString(report, markdown(command, results));
        double words = results.stream()
                .filter(r -> r.condition().equals(CLEAN.name()) && r.kind().equals("한국어 본문"))
                .mapToDouble(Result::words)
                .average()
                .orElseThrow();
        assertThat(words).as("원본 품질의 한국어 어절. 표: " + report.toAbsolutePath()).isGreaterThanOrEqualTo(CLEAN_WORD_TARGET);
    }

    private Result read(OcrTextExtractor extractor, Document document, Font font, Condition condition)
            throws Exception {
        Path file = Files.createTempFile(dir, "scan-", ".pdf");
        Files.write(file, ScanSimulator.scan(document.lines(), font, condition));
        long started = System.nanoTime();
        String text = extractor.extract(file, "pdf").text();
        long millis = Duration.ofNanos(System.nanoTime() - started).toMillis();
        String truth = String.join("\n", document.lines());
        return new Result(
                condition.name(),
                document.kind(),
                (double) distance(squeeze(truth), squeeze(text))
                        / squeeze(truth).length(),
                foundWords(truth, text),
                document.keys().stream().filter(text::contains).toList(),
                document.keys().size(),
                millis);
    }

    private static Font font(String name, float size) throws Exception {
        String directory = System.getProperty("ocr.eval.fonts");
        Font font = directory == null
                ? new Font(name, Font.PLAIN, 1)
                : Font.createFont(
                        Font.TRUETYPE_FONT, Path.of(directory, name + ".ttf").toFile());
        assertThat(font.getFamily(Locale.ENGLISH).replace(" ", ""))
                .as("글꼴이 없으면 -Docr.eval.fonts 로 폴더를 준다")
                .isEqualTo(name);
        return font.deriveFont(size);
    }

    private static String squeeze(String text) {
        return text.replaceAll("\\s+", "");
    }

    /** 원문의 어절 중 그대로 읽은 비율 — 검색에 걸리는 정도 */
    private static double foundWords(String truth, String text) {
        List<String> read = new ArrayList<>(Arrays.asList(text.split("\\s+")));
        String[] words = truth.split("\\s+");
        return (double) Arrays.stream(words).filter(read::remove).count() / words.length;
    }

    /** 편집 거리 */
    private static int distance(String a, String b) {
        int[] previous = new int[b.length() + 1];
        Arrays.setAll(previous, j -> j);
        for (int i = 1; i <= a.length(); i++) {
            int[] current = new int[b.length() + 1];
            current[0] = i;
            for (int j = 1; j <= b.length(); j++) {
                int replaced = previous[j - 1] + (a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1);
                current[j] = Math.min(replaced, Math.min(previous[j], current[j - 1]) + 1);
            }
            previous = current;
        }
        return previous[b.length()];
    }

    private static String markdown(String command, List<Result> results) throws IOException {
        List<String> kinds = DOCUMENTS.stream().map(Document::kind).toList();
        var report = new StringBuilder("# OCR 정확도\n\n엔진: " + version(command) + ", 문서 " + results.size() + "쪽\n");
        report.append(table("그대로 읽은 어절", kinds, results, Result::words));
        report.append(table("틀린 글자(편집 거리 / 원문 글자 수)", kinds, results, Result::charError));
        report.append(table(
                "한 글자도 틀리지 않은 중요한 값(번호·주소·영어 낱말)",
                kinds,
                results,
                r -> (double) r.keysFound().size() / r.keys()));
        report.append("\n## 값마다 그대로 읽은 비율(모든 조건)\n\n| 값 | 비율 |\n|---|---|\n");
        for (Document document : DOCUMENTS) {
            List<Result> rows = results.stream()
                    .filter(r -> r.kind().equals(document.kind()))
                    .toList();
            for (String key : document.keys()) {
                long found =
                        rows.stream().filter(r -> r.keysFound().contains(key)).count();
                report.append(String.format("| %s | %d/%d |%n", key, found, rows.size()));
            }
        }
        report.append("\n## 한 쪽을 읽는 시간(").append(PARALLELISM).append("개 동시)\n\n| 조건 | 평균 | 최대 |\n|---|---|---|\n");
        byCondition(results).forEach((condition, rows) -> {
            var millis = rows.stream().mapToLong(Result::millis).summaryStatistics();
            report.append(String.format(
                    "| %s | %.1f초 | %.1f초 |%n", condition, millis.getAverage() / 1000, millis.getMax() / 1000.0));
        });
        return report.toString();
    }

    private static String table(
            String title, List<String> kinds, List<Result> results, ToDoubleFunction<Result> metric) {
        var table = new StringBuilder("\n## " + title + "\n\n| 조건 | " + String.join(" | ", kinds) + " |\n");
        table.append("|---".repeat(kinds.size() + 1)).append("|\n");
        byCondition(results).forEach((condition, rows) -> {
            table.append("| ").append(condition);
            for (String kind : kinds) {
                double average = rows.stream()
                        .filter(r -> r.kind().equals(kind))
                        .mapToDouble(metric)
                        .average()
                        .orElseThrow();
                table.append(String.format(" | %.1f%%", average * 100));
            }
            table.append(" |\n");
        });
        return table.toString();
    }

    private static Map<String, List<Result>> byCondition(List<Result> results) {
        return results.stream().collect(groupingBy(Result::condition, LinkedHashMap::new, toList()));
    }

    private static String version(String command) throws IOException {
        Process process = new ProcessBuilder(command, "--version")
                .redirectErrorStream(true)
                .start();
        return new String(process.getInputStream().readAllBytes())
                .lines()
                .findFirst()
                .orElse("?");
    }
}
