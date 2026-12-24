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
import java.util.List;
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
