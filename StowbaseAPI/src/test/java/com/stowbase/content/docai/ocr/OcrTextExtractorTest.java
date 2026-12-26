package com.stowbase.content.docai.ocr;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.stowbase.content.docai.config.DocumentAiProperty;
import com.stowbase.content.docai.extract.ExtractionException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.core.io.ClassPathResource;

class OcrTextExtractorTest {

    @TempDir
    Path dir;

    @BeforeEach
    void requireEngine() {
        OcrFixtures.assumeEngine();
    }

    @Test
    void 이미지에서_줄을_지켜_글자를_읽는다() throws Exception {
        var text = extractor(OcrFixtures.property(5, Duration.ofMinutes(2)), 1_000)
                .extract(file(OcrFixtures.png("Quarterly Budget Report", "RRN 900101-1234567")), "png");

        assertThat(text.text().lines()).containsExactly("Quarterly Budget Report", "RRN 900101-1234567");
        assertThat(text.truncated()).isFalse();
    }

    /** 글꼴이 없는 서버에서도 돌게 그려 둔 그림(나눔고딕)을 쓴다 */
    @Test
    void 한국어를_원본의_띄어쓰기대로_읽는다() throws Exception {
        byte[] image = new ClassPathResource("files/ocr-korean.png").getContentAsByteArray();

        var text =
                extractor(OcrFixtures.property(5, Duration.ofMinutes(2)), 1_000).extract(file(image), "png");

        assertThat(text.text().lines())
                .containsExactly(
                        "본 계약은 문서 관리 시스템의 공급과 유지보수에 관한 사항을 정한다.",
                        "담당자 홍길동 주민등록번호 900101-1234567",
                        "계약 기간은 2026년 1월 1일부터 2026년 12월 31일까지로 한다.");
    }

    @Test
    void 스캔_PDF_는_쪽마다_읽고_쪽_상한을_넘으면_잘림으로_남긴다() throws Exception {
        byte[] pdf = OcrFixtures.scannedPdf("First Page", "Second Page", "Third Page");

        var text =
                extractor(OcrFixtures.property(2, Duration.ofMinutes(2)), 1_000).extract(file(pdf), "pdf");

        assertThat(text.text()).contains("First Page", "Second Page").doesNotContain("Third");
        assertThat(text.pageAt(text.text().indexOf("Second"))).isEqualTo(2);
        assertThat(text.truncated()).isTrue();
    }

    @Test
    void 고른_쪽만_읽고_원래_쪽_번호를_남긴다() throws Exception {
        byte[] pdf = OcrFixtures.scannedPdf("First Page", "Second Page", "Third Page", "Fourth Page");
        var extractor = extractor(OcrFixtures.property(2, Duration.ofMinutes(2)), 1_000);

        var text = extractor.extract(file(pdf), "pdf", List.of(2, 4));
        assertThat(text.text().lines()).containsExactly("Second Page", "Fourth Page");
        assertThat(text.pageAt(0)).isEqualTo(2);
        assertThat(text.pageAt(text.text().indexOf("Fourth"))).isEqualTo(4);
        assertThat(text.truncated()).isFalse(); // 상한은 고른 쪽만 센다

        var capped = extractor.extract(file(pdf), "pdf", List.of(2, 3, 4));
        assertThat(capped.text()).contains("Third").doesNotContain("Fourth");
        assertThat(capped.truncated()).isTrue();

        assertThat(extractor.extract(file(pdf), "pdf", List.of(4, 9)).text())
                .as("첨부 PDF 의 쪽 번호는 본문보다 클 수 있다")
                .isEqualToIgnoringWhitespace("Fourth Page");
        assertThat(extractor.extract(file(pdf), "pdf", List.of(9)).isBlank()).isTrue();
    }

    @Test
    void 글자가_없는_PDF_는_찾은_쪽을_먼저_넣고_남는_자리는_앞쪽부터_채운다() {
        var extractor = extractor(OcrFixtures.property(3, Duration.ofMinutes(2)), 1_000);

        assertThat(extractor.choosePages(3, List.of(2))).as("다 읽는다").isEmpty();
        assertThat(extractor.choosePages(9, List.of(8))).containsExactly(1, 2, 8);
        assertThat(extractor.choosePages(9, List.of(5, 6, 7, 8))).containsExactly(5, 6, 7);
        assertThat(extractor.choosePages(9, List.of())).containsExactly(1, 2, 3);
    }

    @Test
    void 여러_쪽_TIFF_는_쪽마다_읽는다() throws Exception {
        byte[] tiff = OcrFixtures.tiff(OcrFixtures.draw("First Page"), OcrFixtures.draw("Second Page"));

        var text =
                extractor(OcrFixtures.property(5, Duration.ofMinutes(2)), 1_000).extract(file(tiff), "tif");

        assertThat(text.text().lines()).containsExactly("First Page", "Second Page");
        assertThat(text.pageAt(text.text().indexOf("Second"))).isEqualTo(2);
        assertThat(text.truncated()).isFalse();
    }

    @Test
    void 글자_수_상한을_넘으면_거기까지만_남긴다() throws Exception {
        var text = extractor(OcrFixtures.property(5, Duration.ofMinutes(2)), 5)
                .extract(file(OcrFixtures.png("Quarterly Budget")), "png");

        assertThat(text.text()).isEqualTo("Quart");
        assertThat(text.truncated()).isTrue();
    }

    @Test
    void 글자가_없는_그림은_빈_본문이다() throws Exception {
        var text = extractor(OcrFixtures.property(5, Duration.ofMinutes(2)), 1_000)
                .extract(file(OcrFixtures.png()), "png");

        assertThat(text.isBlank()).isTrue();
    }

    @Test
    void 한_쪽도_못_읽고_시간이_다_되면_실패다() throws Exception {
        var extractor = extractor(OcrFixtures.property(5, Duration.ofMillis(1)), 1_000);
        Path file = file(OcrFixtures.png("Budget"));

        assertThatThrownBy(() -> extractor.extract(file, "png"))
                .isInstanceOfSatisfying(
                        ExtractionException.class,
                        e -> assertThat(e.getReason()).isEqualTo(ExtractionException.Reason.TIMEOUT));
    }

    @Test
    void 손상된_파일은_실패다() {
        var extractor = extractor(OcrFixtures.property(5, Duration.ofMinutes(1)), 1_000);

        assertThatThrownBy(() -> extractor.extract(file("not an image".getBytes()), "png"))
                .isInstanceOf(ExtractionException.class);
    }

    private static OcrTextExtractor extractor(DocumentAiProperty.Ocr property, int writeLimit) {
        return new OcrTextExtractor(property, writeLimit);
    }

    private Path file(byte[] content) throws Exception {
        return Files.write(dir.resolve("source"), content);
    }
}
