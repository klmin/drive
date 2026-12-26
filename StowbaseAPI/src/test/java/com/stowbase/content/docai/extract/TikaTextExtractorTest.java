package com.stowbase.content.docai.extract;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.stowbase.content.docai.config.DocumentAiProperty;
import com.stowbase.content.docai.ocr.OcrFixtures;
import com.stowbase.drive.application.file.properties.FileContentProperty;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.encryption.AccessPermission;
import org.apache.pdfbox.pdmodel.encryption.StandardProtectionPolicy;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.pdmodel.interactive.documentnavigation.outline.PDDocumentOutline;
import org.apache.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem;
import org.apache.poi.common.usermodel.PictureType;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.util.unit.DataSize;
import org.xml.sax.SAXException;
import org.xml.sax.helpers.AttributesImpl;

class TikaTextExtractorTest {

    private static final FileContentProperty FILE_CONTENT = new FileContentProperty(
            DataSize.ofMegabytes(10), 50_000, DataSize.ofMegabytes(10), DataSize.ofKilobytes(512), 80);

    private static final DocumentAiProperty.Extract LIMITS =
            new DocumentAiProperty.Extract(DataSize.ofMegabytes(50), 2_000_000, Duration.ofSeconds(30), Set.of("pdf"));

    @TempDir
    Path dir;

    private TikaTextExtractor extractor = extractor(2_000_000, Duration.ofSeconds(30));

    @AfterEach
    void close() {
        extractor.close();
    }

    @Test
    void 평문은_인코딩을_감지해_읽는다() throws Exception {
        Path utf8 = write("a.txt", "드라이브 본문입니다.\n둘째 줄", StandardCharsets.UTF_8);
        Path ms949 = write("b.txt", "한글 윈도우 인코딩으로 저장된 문서의 본문입니다. 충분히 길어야 감지가 됩니다.", Charset.forName("MS949"));

        assertThat(extractor.extract(utf8, "txt").text()).isEqualTo("드라이브 본문입니다.\n둘째 줄");
        assertThat(extractor.extract(ms949, "txt").text()).startsWith("한글 윈도우 인코딩");
    }

    /** Tika 는 tesseract 가 깔린 서버에서 스스로 OCR 한다 — 그러면 대기열·동시 수·격리 프로세스를 거치지 않는다 */
    @Test
    void 그림뿐인_PDF_를_스스로_OCR_하지_않는다() throws Exception {
        OcrFixtures.assumeEngine();
        Path file = Files.write(dir.resolve("scan.pdf"), OcrFixtures.scannedPdf("Quarterly budget report 2026"));

        assertThat(extractor.extract(file, "pdf").text()).isBlank();
    }

    @Test
    void 글자를_대부분_유니코드로_바꾸지_못한_PDF_만_읽지_못한_것으로_본다() throws Exception {
        Path broken = Files.write(dir.resolve("broken-font.pdf"), OcrFixtures.unmappedPdf("Quarterly budget", "- 1 -"));
        Path header =
                Files.write(dir.resolve("broken-header.pdf"), OcrFixtures.unmappedPdf("Header", "Quarterly budget"));

        ExtractedText lost = extractor.extract(broken, "pdf");
        assertThat(lost.text().strip()).isEqualTo("- 1 -");
        assertThat(lost.unreadable()).isTrue();

        ExtractedText readable = extractor.extract(header, "pdf");
        assertThat(readable.text().strip()).isEqualTo("Quarterly budget");
        assertThat(readable.unreadable()).isFalse();
    }

    @Test
    void 글자가_그림이나_도형으로만_있는_쪽을_찾는다() throws Exception {
        String body = "This page has enough letters to be read without any help from the recognizer.";
        Path mixed = Files.write(
                dir.resolve("mixed.pdf"),
                OcrFixtures.mixedPdf(
                        body,
                        OcrFixtures.SCANNED + "Scanned Page",
                        "Chapter 2", // 글자가 적을 뿐인 쪽
                        OcrFixtures.OUTLINED + "Outlined Page of a report"));
        Path drawn = Files.write(
                dir.resolve("drawn.pdf"),
                OcrFixtures.mixedPdf(OcrFixtures.OUTLINED + "Outlined Page of a report", OcrFixtures.SCANNED + "Scan"));

        ExtractedText partly = extractor.extract(mixed, "pdf");
        assertThat(partly.unreadablePages()).containsExactly(2, 4);
        assertThat(partly.unreadable()).isFalse(); // 1쪽이 본문이다
        assertThat(partly.text()).contains(body);

        ExtractedText nothing = extractor.extract(drawn, "pdf");
        assertThat(nothing.unreadablePages()).containsExactly(1, 2);
        assertThat(nothing.unreadable()).isTrue();
    }

    @Test
    void 그림이_없거나_파일이_깨졌으면_고르지_않고_시간이_다_되면_보지_못한_쪽도_고른다() throws Exception {
        assertThat(new DrawnPageFinder(System.nanoTime() + 1_000_000_000L)
                        .find(
                                Files.write(dir.resolve("a.pdf"), OcrFixtures.mixedPdf("text", "text")),
                                List.of(1, 2, 9)))
                .isEmpty();
        Path scan = Files.write(dir.resolve("b.pdf"), OcrFixtures.mixedPdf(OcrFixtures.SCANNED + "Scan"));
        assertThat(new DrawnPageFinder(System.nanoTime() - 1).find(scan, List.of(1, 7)))
                .containsExactly(1, 7);
        var midway = new DrawnPageFinder(0) {
            private int checks;

            @Override
            boolean expired() {
                return ++checks > 2; // 열기 전, 1쪽을 보기 전 다음 — 1쪽을 보는 도중
            }
        };
        assertThat(midway.find(dir.resolve("a.pdf"), List.of(1, 2))).containsExactly(1, 2);
        assertThat(new DrawnPageFinder(System.nanoTime() + 1_000_000_000L)
                        .find(Files.writeString(dir.resolve("c.pdf"), "broken"), List.of(1)))
                .isEmpty();
    }

    @Test
    void 문서에_든_그림을_스스로_OCR_하지_않는다() throws Exception {
        OcrFixtures.assumeEngine();
        Path file = dir.resolve("a.docx");
        try (var document = new XWPFDocument();
                OutputStream out = Files.newOutputStream(file)) {
            var run = document.createParagraph().createRun();
            run.setText("본문");
            run.addPicture(
                    new ByteArrayInputStream(OcrFixtures.png("Quarterly budget report 2026")),
                    PictureType.PNG,
                    "a.png",
                    4_000_000,
                    1_000_000);
            document.write(out);
        }

        assertThat(extractor.extract(file, "docx").text()).contains("본문").doesNotContainIgnoringCase("budget");
    }

    @Test
    void 평문이_상한을_넘으면_잘라서_truncated() throws Exception {
        extractor = extractor(10, Duration.ofSeconds(30));
        Path file = write("long.txt", "0123456789abcdef", StandardCharsets.UTF_8);

        ExtractedText result = extractor.extract(file, "txt");

        assertThat(result.text()).isEqualTo("0123456789");
        assertThat(result.truncated()).isTrue();
    }

    @Test
    void docx_문단은_줄바꿈으로_나뉜다() throws Exception {
        Path file = dir.resolve("a.docx");
        try (var doc = new XWPFDocument();
                OutputStream out = Files.newOutputStream(file)) {
            doc.createParagraph().createRun().setText("첫 문단입니다.");
            doc.createParagraph().createRun().setText("Second paragraph.");
            doc.write(out);
        }

        ExtractedText result = extractor.extract(file, "docx");

        assertThat(result.text()).contains("첫 문단입니다.\nSecond paragraph.");
        assertThat(result.truncated()).isFalse();
    }

    @Test
    void pdf_는_페이지_시작_위치를_기록한다() throws Exception {
        Path file = pdf("page one text", "page two text");

        ExtractedText result = extractor.extract(file, "pdf");

        assertThat(result.pageStarts()).hasSize(2);
        assertThat(result.pageAt(result.text().indexOf("page one"))).isEqualTo(1);
        assertThat(result.pageAt(result.text().indexOf("page two"))).isEqualTo(2);
    }

    @Test
    void 파싱_중_상한에_걸리면_거기까지_남기고_truncated() throws Exception {
        extractor = extractor(8, Duration.ofSeconds(30));
        Path file = pdf("abcdefghijklmnop");

        ExtractedText result = extractor.extract(file, "pdf");

        assertThat(result.text()).hasSize(8);
        assertThat(result.truncated()).isTrue();
    }

    @Test
    void 깨진_파일은_PARSE_ERROR() throws Exception {
        Path valid = pdf("broken soon");
        byte[] bytes = Files.readAllBytes(valid);
        Path file = Files.write(dir.resolve("broken.pdf"), java.util.Arrays.copyOf(bytes, bytes.length / 3));

        assertThatThrownBy(() -> extractor.extract(file, "pdf"))
                .isInstanceOfSatisfying(
                        ExtractionException.class,
                        e -> assertThat(e.failReason()).startsWith(ExtractionException.Reason.PARSE_ERROR.name()));
    }

    @Test
    void 시간_상한을_넘으면_TIMEOUT() throws Exception {
        extractor = extractor(2_000_000, Duration.ZERO);
        Path file = pdf("slow");

        assertThatThrownBy(() -> extractor.extract(file, "pdf"))
                .isInstanceOfSatisfying(
                        ExtractionException.class,
                        e -> assertThat(e.failReason()).startsWith(ExtractionException.Reason.TIMEOUT.name()));
    }

    @Test
    void PDF_줄_끝_낱말을_다음_줄과_붙이지_않는다() throws Exception {
        assertThat(extractor
                        .extract(linedPdf("Item 1 548", "Item 2 685"), "pdf")
                        .text())
                .contains("Item 1 548" + ExtractedText.LINE_END + "Item 2 685");
        // 줄이 바뀌며 끊긴 번호는 잇는다
        assertThat(extractor.extract(linedPdf("Tel 010-1234-", "5678"), "pdf").text())
                .contains("Tel 010-1234-5678");
    }

    @Test
    void 줄_끝에서_한글_낱말은_잇고_그_밖에는_한_번만_띄운다() throws Exception {
        assertThat(joined("발생한 날", "부터")).isEqualTo("발생한 날부터");
        assertThat(joined("배상한다.", "다음")).isEqualTo("배상한다. 다음");
        assertThat(joined("합계", "100원")).isEqualTo("합계 100원");
        assertThat(joined("이를 ", "위반한")).isEqualTo("이를 위반한");
        assertThat(joined("データ サー", "バー")).isEqualTo("データ サーバー");
        assertThat(joined("hong@", "example.com")).isEqualTo("hong@example.com");
    }

    @Test
    void 줄_끝_표시는_글자_수_상한에_세지_않는다() throws Exception {
        extractor = extractor(9, Duration.ofSeconds(30));

        ExtractedText result = extractor.extract(linedPdf("abc", "def", "ghijk"), "pdf");

        assertThat(result.text().replace(String.valueOf(ExtractedText.LINE_END), ""))
                .isEqualTo("abcdefghi");
        assertThat(result.truncated()).isTrue();
    }

    private static String joined(String line, String next) throws SAXException {
        var handler = new TikaTextExtractor.PageTrackingHandler(1000, false);
        handler.startElement("", "p", "p", new AttributesImpl());
        handler.characters(line.toCharArray(), 0, line.length());
        handler.ignorableWhitespace(new char[] {'\n'}, 0, 1);
        handler.characters(next.toCharArray(), 0, next.length());
        handler.ignorableWhitespace(new char[] {'\n'}, 0, 1);
        handler.endElement("", "p", "p");
        return handler.result(false, List.of())
                .text()
                .replace(ExtractedText.LINE_END, ' ')
                .stripTrailing();
    }

    private Path linedPdf(String... lines) throws IOException {
        Path file = dir.resolve("lined.pdf");
        try (var doc = new PDDocument()) {
            var page = new PDPage();
            doc.addPage(page);
            try (var content = new PDPageContentStream(doc, page)) {
                content.beginText();
                content.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
                content.newLineAtOffset(72, 700);
                for (String line : lines) {
                    content.showText(line);
                    content.newLineAtOffset(0, -14);
                }
                content.endText();
            }
            doc.save(file.toFile());
        }
        return file;
    }

    @Test
    void 비교용은_PDF_줄바꿈을_살리고_책갈피를_뺀다() throws Exception {
        Path file = dir.resolve("lines.pdf");
        try (var doc = new PDDocument()) {
            var page = new PDPage();
            doc.addPage(page);
            try (var content = new PDPageContentStream(doc, page)) {
                content.beginText();
                content.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
                content.newLineAtOffset(72, 700);
                content.showText("Item 1 548");
                content.newLineAtOffset(0, -14);
                content.showText("Item 2 685");
                content.endText();
            }
            var outline = new PDDocumentOutline();
            var bookmark = new PDOutlineItem();
            bookmark.setTitle("Bookmark");
            outline.addLast(bookmark);
            doc.getDocumentCatalog().setDocumentOutline(outline);
            doc.save(file.toFile());
        }

        try (var parser = BoundedParser.fixedThreads("test-", 1, LIMITS.timeout())) {
            var comparing = TikaTextExtractor.forCompare(LIMITS, FILE_CONTENT, parser);
            assertThat(comparing.extract(file, "pdf").text().strip()).isEqualTo("Item 1 548\nItem 2 685");
        }
        assertThat(extractor.extract(file, "pdf").text()).contains("Bookmark");
    }

    @Test
    void 암호가_걸린_문서는_ENCRYPTED_로_알린다() throws Exception {
        var file = dir.resolve("locked.pdf");
        try (var doc = new PDDocument()) {
            doc.addPage(new PDPage());
            doc.protect(new StandardProtectionPolicy("owner", "user", new AccessPermission()));
            doc.save(file.toFile());
        }

        assertThatThrownBy(() -> extractor.extract(file, "pdf"))
                .isInstanceOfSatisfying(
                        ExtractionException.class,
                        e -> assertThat(e.getReason()).isEqualTo(ExtractionException.Reason.ENCRYPTED));
    }

    private static TikaTextExtractor extractor(int writeLimit, Duration timeout) {
        return new TikaTextExtractor(
                new DocumentAiProperty.Extract(
                        DataSize.ofMegabytes(50), writeLimit, timeout, Set.of("pdf", "docx", "txt")),
                FILE_CONTENT);
    }

    private Path write(String name, String text, Charset charset) throws IOException {
        return Files.write(dir.resolve(name), text.getBytes(charset));
    }

    private Path pdf(String... pages) throws IOException {
        Path file = dir.resolve("doc.pdf");
        try (var doc = new PDDocument()) {
            for (String page : pages) {
                var pdPage = new PDPage();
                doc.addPage(pdPage);
                try (var content = new PDPageContentStream(doc, pdPage)) {
                    content.beginText();
                    content.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
                    content.newLineAtOffset(72, 700);
                    content.showText(page);
                    content.endText();
                }
            }
            doc.save(file.toFile());
        }
        return file;
    }
}
