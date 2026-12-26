package com.stowbase.content.docai.compare;

import static org.assertj.core.api.Assertions.assertThat;

import com.stowbase.content.docai.compare.TextChange.Segment;
import com.stowbase.content.docai.compare.TextChange.Type;
import com.stowbase.content.docai.config.DocumentAiProperty;
import com.stowbase.content.docai.extract.BoundedParser;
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

    @Test
    void 번호나_전체_쪽수를_지우거나_붙인_것은_보인다() {
        assertBothChanged(pages("부록 1\nA", "부록 2\nB", "부록 3\nC"), pages("부록\nA", "부록\nB", "부록\nC"));
        assertBothChanged(pages("부록 1\nA", "부록 2\nB"), pages("부록\nA", "B"));
        assertBothChanged(pages("Page 1\nA", "Page 2\nB"), pages("Page\nA", "Page\nB"));
        assertBothChanged(pages("Page 1\nA", "Page 2\nB"), pages("Page 1\nA", "Page 1\nB"));
        assertBothChanged(pages("A\n1번 금액 1", "B\n1번 금액 2"), pages("A\n1번 금액", "B\n1번 금액"));
        assertBothChanged(pages("표지", "A 1 2\nx", "A 1 3\ny"), pages("표지", "A 2 1\nx", "A 3 1\ny"));
        assertBothChanged(pages("부록 1/2", "부록 2/2"), pages("부록 1/2", "부록 2"));
        assertBothChanged(pages("1/2 회차\nA", "2/2 회차\nB"), pages("1 회차\nA", "2 회차\nB"));
        assertBothChanged(pages("Page 1 of 2\nA", "Page 2 of 2\nB"), pages("Page 1\nA", "Page 2\nB"));
    }

    @Test
    void 날짜가_바뀌거나_머리글이_표지로_옮겨진_것은_보인다() {
        assertBothChanged(
                pages("시행 1/2/2026\nA", "시행 2/2/2026\nB\nC"),
                pages("시행 1/3/2026\nA", "시행 2/3/2026\nB", "시행 3/3/2026\nC"));
        assertBothChanged(pages("표지", "X p.2\nA", "X p.3\nB"), pages("X p.2\n표지", "A", "B"));
    }

    @Test
    void 쪽마다_하나씩인_조항이_합쳐지거나_옮겨진_것은_보인다() {
        assertBothChanged(pages("제1조\nA", "제2조\nB", "제3조\nC"), pages("제1조\nA", "제2조\nB\nC"));
        assertBothChanged(pages("제1조\nA\nB", "제2조\nC", "제3조\nD"), pages("제1조\nA", "제2조\nB\nC", "제3조\nD"));
    }

    @Test
    void 똑같은_쪽이_되풀이되는_문서에서_한_쪽을_지운_것은_보인다() {
        String page = "계약 내역\n상품 A\n상품 B\n상품 C\n상품 D\n상품 E\n상품 F\n상품 G\n상품 H\n서명 완료";
        assertBothChanged(pages(page, page, page), pages(page, page));
    }

    /** 되풀이되는 줄과 본문이 섞인 문서에서 아무 줄이나 하나 지우거나 바꾸거나 옮기거나, 모든 쪽의 같은 줄을 함께 바꾼다 */
    @Test
    void 어느_줄이_바뀌어도_숨기지_않는다() {
        var random = new Random(5);
        String[] texts = {"승인", "비밀", "가", "나", "제목", "부록 #", "부록 #/N", "Page # of N", "Page #", "Page", "부록", "C 1 #"};
        for (int round = 0; round < 20_000; round++) {
            var before = new ArrayList<List<String>>();
            int count = 2 + random.nextInt(4);
            for (int page = 0; page < count; page++) {
                var lines = new ArrayList<String>();
                for (int i = 0, size = 1 + random.nextInt(5); i < size; i++) {
                    lines.add(numbered(texts[random.nextInt(texts.length)], page, count));
                }
                before.add(lines);
            }
            var after = new ArrayList<List<String>>();
            before.forEach(lines -> after.add(new ArrayList<>(lines)));
            if (random.nextInt(3) == 0) {
                // 모든 쪽의 첫 줄을 같은 머리글로 두고 함께 바꾼다
                String from = texts[random.nextInt(texts.length)];
                String to = texts[random.nextInt(texts.length)];
                for (int page = 0; page < count; page++) {
                    before.get(page).set(0, numbered(from, page, count));
                    after.get(page).set(0, numbered(to, page, count));
                }
                if (!from.equals(to)) {
                    assertThat(changed(joined(before), joined(after)))
                            .as("%s -> %s", before, after)
                            .isNotEmpty();
                }
                continue;
            }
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

    private static String numbered(String text, int page, int count) {
        return text.replace("#", String.valueOf(page + 1)).replace("N", String.valueOf(count));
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

        try (var parser = BoundedParser.fixedThreads("test-", 1, limits.timeout())) {
            var extractor = TikaTextExtractor.forCompare(limits, fileContent, parser);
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

    private static void assertBothChanged(ExtractedText one, ExtractedText other) {
        assertChanged(one, other);
        assertChanged(other, one);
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
