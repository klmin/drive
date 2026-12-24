package com.stowbase.content.docai.ocr;

import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.stowbase.content.docai.config.DocumentAiProperty;
import java.awt.Color;
import java.awt.Font;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.Duration;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.graphics.image.LosslessFactory;
import org.springframework.util.unit.DataSize;

/** 글자를 그림으로 그린 이미지·스캔 PDF */
public final class OcrFixtures {

    private OcrFixtures() {}

    public static DocumentAiProperty.Ocr property(int maxPages, Duration timeout) {
        return property("tesseract", maxPages, timeout);
    }

    public static DocumentAiProperty.Ocr property(String command, int maxPages, Duration timeout) {
        return new DocumentAiProperty.Ocr(
                true,
                command,
                "kor+eng",
                maxPages,
                2400,
                timeout,
                Duration.ofMinutes(1),
                DataSize.ofMegabytes(512),
                50_000_000,
                30,
                DataSize.ofGigabytes(1),
                1,
                Duration.ofMillis(100));
    }

    public static boolean engineInstalled() {
        return new Tesseract(property(1, Duration.ofMinutes(1))).available();
    }

    /** CI 는 엔진을 깔아 두므로 건너뛰지 않는다 — 설치 단계가 빠지면 실패한다 */
    public static void assumeEngine() {
        assumeTrue(System.getenv("CI") != null || engineInstalled(), "tesseract(kor, eng) not installed");
    }

    public static byte[] png(String... lines) throws IOException {
        var out = new ByteArrayOutputStream();
        ImageIO.write(draw(lines), "png", out);
        return out.toByteArray();
    }

    /** 쪽마다 그림 한 장뿐인 PDF */
    public static byte[] scannedPdf(String... pages) throws IOException {
        try (var document = new PDDocument()) {
            for (String line : pages) {
                var page = new PDPage(PDRectangle.A4);
                document.addPage(page);
                try (var content = new PDPageContentStream(document, page)) {
                    float width = PDRectangle.A4.getWidth();
                    content.drawImage(LosslessFactory.createFromImage(document, draw(line)), 0, 400, width, width / 4);
                }
            }
            var out = new ByteArrayOutputStream();
            document.save(out);
            return out.toByteArray();
        }
    }

    /** 쪽마다 그림 한 장인 TIFF(팩스·스캐너) */
    public static byte[] tiff(BufferedImage... pages) throws IOException {
        var out = new ByteArrayOutputStream();
        var writer = ImageIO.getImageWritersByFormatName("tiff").next();
        try (var output = ImageIO.createImageOutputStream(out)) {
            writer.setOutput(output);
            writer.prepareWriteSequence(null);
            for (BufferedImage page : pages) {
                writer.writeToSequence(new IIOImage(page, null, null), null);
            }
            writer.endWriteSequence();
        } finally {
            writer.dispose();
        }
        return out.toByteArray();
    }

    static BufferedImage draw(String... lines) {
        var image = new BufferedImage(1600, 400, BufferedImage.TYPE_INT_RGB);
        var graphics = image.createGraphics();
        graphics.setColor(Color.WHITE);
        graphics.fillRect(0, 0, image.getWidth(), image.getHeight());
        graphics.setColor(Color.BLACK);
        graphics.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        graphics.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 60));
        for (int i = 0; i < lines.length; i++) {
            graphics.drawString(lines[i], 100, 120 + 100 * i);
        }
        graphics.dispose();
        return image;
    }
}
