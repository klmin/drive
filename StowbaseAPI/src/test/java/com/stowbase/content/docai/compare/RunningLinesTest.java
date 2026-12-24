package com.stowbase.content.docai.compare;

import static org.assertj.core.api.Assertions.assertThat;

import com.stowbase.content.docai.compare.TextChange.Segment;
import com.stowbase.content.docai.compare.TextChange.Type;
import com.stowbase.content.docai.config.DocumentAiProperty;
import com.stowbase.content.docai.extract.ExtractedText;
import com.stowbase.content.docai.extract.TikaTextExtractor;
import com.stowbase.drive.application.file.properties.FileContentProperty;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.stream.IntStream;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.util.unit.DataSize;

class RunningLinesTest {

    private static final TextComparer COMPARER = new TextComparer(500, 200_000);

    @TempDir
    Path dir;

    @Test
    void 머리글은_한_번만_두고_쪽_번호는_지운다() {
        var pages = pages("계약서 v1\n가\n1 / 3", "계약서 v1\n나\n2 / 3", "계약서 v1\n다\n3 / 3");

        assertThat(RunningLines.hoist(pages, pages).before()).isEqualTo("계약서 v1\n가\n나\n다\n");
    }

    @Test
    void 쪽이_밀려도_늘어난_문단만_바뀐_것이다() {
        var before = pages("계약서\n가\n나\nPage 1 of 2", "계약서\n다\n라\nPage 2 of 2");
        var after = pages("계약서\n가\n신설\nPage 1 of 3", "계약서\n나\n다\nPage 2 of 3", "계약서\n라\nPage 3 of 3");

        assertThat(changed(before, after)).containsExactly("+신설\n");
    }

    @Test
    void 표지에_없거나_홀수_짝수_쪽이_다른_머리글도_걷는다() {
        assertThat(changed(pages("표지", "회사\n가\n나\n2", "회사\n다\n3"), pages("표지", "회사\n가\n신설\n2", "회사\n나\n3", "회사\n다\n4")))
                .containsExactly("+신설\n");
        assertThat(changed(
                        pages("회사\n가\n나", "제목\n다\n라", "회사\n마\n바", "제목\n사\n아"),
                        pages("회사\n가\n신설", "제목\n나\n다", "회사\n라\n마", "제목\n바\n사", "회사\n아")))
                .containsExactly("+신설\n");
    }

    /** 걷어 내느라 진짜 변경을 놓치면 안 된다 */
    @Test
    void 되풀이되는_줄이_바뀐_것은_보인다() {
        // 머리글 전체, 표지에서만, 가운데 쪽에서만, 마지막 쪽에서만
        assertChanged(pages("2판\n가\n1", "2판\n나\n2"), pages("3판\n가\n1", "3판\n나\n2"));
        assertChanged(pages("비밀\n가", "비밀\n나", "비밀\n다"), pages("가", "비밀\n나", "비밀\n다"));
        assertChanged(pages("비밀\n가", "비밀\n나", "비밀\n다"), pages("비밀\n가", "나", "비밀\n다"));
        assertChanged(pages("비밀\n가", "비밀\n나", "비밀\n다"), pages("비밀\n가", "비밀\n나", "다"));
        assertThat(changed(pages("가\n합격", "나\n합격", "다\n합격"), pages("가\n합격", "나\n불합격", "다\n합격")))
                .containsExactly("-합격\n", "+불합격\n");
        assertChanged(pages("가\n☐", "나\n☐"), pages("가\n☑", "나\n☑"));
        assertChanged(pages("가\n☐ 1", "나\n☐ 2"), pages("가\n☑ 1", "나\n☑ 2"));
    }

    @Test
    void 쪽_번호가_아닌_숫자가_바뀐_것은_보인다() {
        // 쪽마다 1씩 커지는 연도
        assertChanged(
                pages("2023년 실적\n가", "2024년 실적\n나", "2025년 실적\n다"), pages("2024년 실적\n가", "2025년 실적\n나", "2026년 실적\n다"));
        assertChanged(pages("가\n합계 100원", "나\n합계 250원"), pages("가\n합계 100원", "나\n합계 260원"));
        // 전체 쪽수와 같은 개정 번호
        assertChanged(
                pages("가\n1 | Rev 3", "나\n2 | Rev 3", "다\n3 | Rev 3"),
                pages("가\n1 | Rev 4", "나\n2 | Rev 4", "다\n3 | Rev 4", "4 | Rev 4"));
    }

    @Test
    void 한_쪽에_여럿인_같은_줄은_하나만_지워도_보인다() {
        var both = pages("제목\n승인\nA\n승인", "제목\n승인\nB\n승인");

        assertChanged(both, pages("제목\nA\n승인", "제목\n승인\nB\n승인"));
        assertChanged(both, pages("제목\nA\n승인", "제목\nB\n승인"));
        String rest = "\n1줄\n2줄\n3줄\n4줄\n5줄\n6줄\n7줄";
        assertChanged(pages("승인\n가\n승인" + rest, "승인\n나\n승인" + rest), pages("승인\n가" + rest, "승인\n나\n승인" + rest));
    }

    @Test
    void 쪽마다_하나씩인_조항의_번호가_바뀐_것은_보인다() {
        assertChanged(
                pages("표지", "Article 1\nA", "Article 2\nB", "Article 3\nC"),
                pages("표지", "Article 2\nA", "Article 3\nB", "Article 4\nC"));
    }

    @Test
    void 되풀이되는_줄의_순서가_한_쪽에서만_바뀐_것은_보인다() {
        String rest = "\n1줄\n2줄\n3줄\n4줄\n5줄\n6줄\n7줄\n8줄\n9줄";
        assertChanged(pages("제목\n지급\n수령" + rest, "제목\n지급\n수령" + rest), pages("제목\n지급\n수령" + rest, "제목\n수령\n지급" + rest));
    }

    @Test
    void 숫자가_많은_긴_줄이나_쪽이_아주_많아도_메모리를_넘지_않는다() {
        var numbers = pages("1 ".repeat(500_000), "1 ".repeat(500_000));
        assertThat(changed(numbers, numbers)).isEmpty();

        var many =
                pages(IntStream.range(0, 200_000).mapToObj(i -> "1 2 3 4\n" + i).toArray(String[]::new));
        assertThat(changed(many, many)).isEmpty();
    }

    /** 되풀이되는 줄과 본문이 섞인 문서에서 아무 줄이나 하나 지우거나 바꾸거나 옮긴다 */
    @Test
    void 어느_줄이_바뀌어도_숨기지_않는다() {
        var random = new Random(5);
        String[] texts = {"승인", "비밀", "가", "나", "제목"};
        for (int round = 0; round < 20_000; round++) {
            var before = new ArrayList<List<String>>();
            for (int page = 0, count = 2 + random.nextInt(4); page < count; page++) {
                var lines = new ArrayList<String>();
                for (int i = 0, size = 1 + random.nextInt(5); i < size; i++) {
                    lines.add(texts[random.nextInt(texts.length)]);
                }
                before.add(lines);
            }
            var after = new ArrayList<List<String>>();
            before.forEach(lines -> after.add(new ArrayList<>(lines)));
            var target = after.get(random.nextInt(after.size()));
            int at = random.nextInt(target.size());
            int other = random.nextInt(target.size());
            if (random.nextBoolean() && !target.get(at).equals(target.get(other))) {
                Collections.swap(target, at, other);
            } else if (random.nextBoolean()) {
                target.remove(at);
            } else {
                target.set(at, "바뀐 줄");
            }

            assertThat(changed(joined(before), joined(after)))
                    .as("%s -> %s", before, after)
                    .isNotEmpty();
        }
    }

    private static ExtractedText joined(List<List<String>> pages) {
        return pages(pages.stream().map(lines -> String.join("\n", lines)).toArray(String[]::new));
    }

    @Test
    void 짧거나_빈_쪽과_기호가_섞여도_그대로_둔다() {
        var pages = pages("1", "#", "", "12345678901");

        assertThat(RunningLines.hoist(pages, pages).before()).isEqualTo("1\n#\n12345678901\n");
        assertThat(RunningLines.hoist(ExtractedText.plain("가", false), pages("가\n1")))
                .isEqualTo(new RunningLines.Pair("가", "가\n1\n"));
    }

    @Test
    void 여러_쪽_PDF_에서_한_줄을_넣으면_그_줄만_바뀐_것이다() throws Exception {
        List<String> lines =
                IntStream.range(0, 40).mapToObj(i -> "Clause " + i + " text").toList();
        var inserted = new ArrayList<>(lines);
        inserted.add(3, "Brand new clause");
        var limits = new DocumentAiProperty.Extract(
                DataSize.ofMegabytes(50), 2_000_000, Duration.ofSeconds(30), Set.of("pdf"));
        var fileContent = new FileContentProperty(
                DataSize.ofMegabytes(10), 50_000, DataSize.ofMegabytes(10), DataSize.ofKilobytes(512), 80);

        try (var extractor = TikaTextExtractor.forCompare(limits, fileContent, 1)) {
            var before = extractor.extract(pdf("before.pdf", lines), "pdf");
            var after = extractor.extract(pdf("after.pdf", inserted), "pdf");

            assertThat(before.pageStarts()).hasSize(4);
            assertThat(after.pageStarts()).hasSize(5);
            assertThat(changed(before, after)).containsExactly("+Brand new clause\n");
        }
    }

    /** 한 쪽에 열 줄, 위에 머리글과 아래에 쪽 번호 */
    private Path pdf(String name, List<String> lines) throws IOException {
        Path file = dir.resolve(name);
        int pageCount = (lines.size() + 9) / 10;
        try (var doc = new PDDocument()) {
            for (int i = 0; i < pageCount; i++) {
                var page = new PDPage();
                doc.addPage(page);
                try (var content = new PDPageContentStream(doc, page)) {
                    content.beginText();
                    content.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
                    content.newLineAtOffset(72, 700);
                    content.showText("Service Agreement");
                    for (String line : lines.subList(i * 10, Math.min(lines.size(), (i + 1) * 10))) {
                        content.newLineAtOffset(0, -14);
                        content.showText(line);
                    }
                    content.newLineAtOffset(0, -60);
                    content.showText("Page " + (i + 1) + " of " + pageCount);
                    content.endText();
                }
            }
            doc.save(file.toFile());
        }
        return file;
    }

    private static void assertChanged(ExtractedText before, ExtractedText after) {
        assertThat(changed(before, after)).isNotEmpty();
    }

    private static List<String> changed(ExtractedText before, ExtractedText after) {
        var texts = RunningLines.hoist(before, after);
        return COMPARER.compare(texts.before(), texts.after()).changes().stream()
                .flatMap(change -> change.segments().stream())
                .filter(segment -> segment.type() != Type.EQUAL)
                .map(RunningLinesTest::signed)
                .toList();
    }

    private static String signed(Segment segment) {
        return (segment.type() == Type.DELETED ? "-" : "+") + segment.text();
    }

    private static ExtractedText pages(String... pages) {
        var text = new StringBuilder();
        var starts = new ArrayList<Integer>();
        for (String page : pages) {
            starts.add(text.length());
            text.append(page).append(page.isEmpty() ? "" : "\n");
        }
        return new ExtractedText(text.toString(), starts, false);
    }
}
