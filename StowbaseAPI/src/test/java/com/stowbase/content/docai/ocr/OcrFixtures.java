package com.stowbase.content.docai.ocr;

import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.stowbase.content.docai.config.DocumentAiProperty;
import java.awt.Color;
import java.awt.Font;
import java.awt.RenderingHints;
import java.awt.font.FontRenderContext;
import java.awt.geom.AffineTransform;
import java.awt.geom.PathIterator;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.Duration;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType0Font;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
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

    /** 쪽마다 글자로 쓴 PDF. {@link #SCANNED} 로 시작하면 그 뒤를 그림으로, {@link #OUTLINED} 면 도형으로 넣는다 */
    public static byte[] mixedPdf(String... pages) throws IOException {
        try (var document = new PDDocument()) {
            for (String text : pages) {
                var page = new PDPage(PDRectangle.A4);
                document.addPage(page);
                try (var content = new PDPageContentStream(document, page)) {
                    if (text.startsWith(SCANNED)) {
                        var image = LosslessFactory.createFromImage(document, draw(text.substring(SCANNED.length())));
                        content.drawImage(image, 0, 400, 595, 300); // 쪽의 36%
                    } else if (text.startsWith(OUTLINED)) {
                        fillOutline(content, text.substring(OUTLINED.length()));
                    } else {
                        content.beginText();
                        content.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
                        content.newLineAtOffset(40, 700);
                        content.showText(text);
                        content.endText();
                    }
                }
            }
            var out = new ByteArrayOutputStream();
            document.save(out);
            return out.toByteArray();
        }
    }

    public static final String SCANNED = "scanned:";
    public static final String OUTLINED = "outlined:";

    private static void fillOutline(PDPageContentStream content, String line) throws IOException {
        var context = new FontRenderContext(null, true, true);
        for (int row = 0; row < 12; row++) {
            var outline = new Font(Font.SANS_SERIF, Font.PLAIN, 24)
                    .createGlyphVector(context, line)
                    .getOutline();
            var place = new AffineTransform(1, 0, 0, -1, 40, 750 - 40 * row);
            float[] p = new float[6];
            float x = 0;
            float y = 0;
            for (var path = outline.getPathIterator(place); !path.isDone(); path.next()) {
                switch (path.currentSegment(p)) {
                    case PathIterator.SEG_MOVETO -> content.moveTo(x = p[0], y = p[1]);
                    case PathIterator.SEG_LINETO -> content.lineTo(x = p[0], y = p[1]);
                    case PathIterator.SEG_QUADTO -> {
                        content.curveTo(
                                x + (p[0] - x) * 2 / 3,
                                y + (p[1] - y) * 2 / 3,
                                p[2] + (p[0] - p[2]) * 2 / 3,
                                p[3] + (p[1] - p[3]) * 2 / 3,
                                p[2],
                                p[3]);
                        x = p[2];
                        y = p[3];
                    }
                    case PathIterator.SEG_CUBICTO -> content.curveTo(p[0], p[1], p[2], p[3], x = p[4], y = p[5]);
                    default -> content.closePath();
                }
            }
            content.fill();
        }
    }

    /** 글꼴에 유니코드 대응이 없는 줄(화면에는 보이지만 추출하면 사라진다)과 멀쩡한 줄이 있는 PDF */
    public static byte[] unmappedPdf(String unmapped, String mapped) throws IOException {
        var out = new ByteArrayOutputStream();
        try (var document = new PDDocument();
                var ttf = PDDocument.class.getResourceAsStream(
                        "/org/apache/pdfbox/resources/ttf/LiberationSans-Regular.ttf")) {
            var page = new PDPage(PDRectangle.A4);
            document.addPage(page);
            try (var content = new PDPageContentStream(document, page)) {
                content.beginText();
                content.newLineAtOffset(72, 700);
                content.setFont(PDType0Font.load(document, ttf), 24);
                content.showText(unmapped);
                content.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 24);
                content.newLineAtOffset(0, -100);
                content.showText(mapped);
                content.endText();
            }
            document.save(out);
        }
        try (var document = Loader.loadPDF(out.toByteArray())) { // 유니코드 대응은 저장할 때 붙는다
            var resources = document.getPage(0).getResources();
            for (COSName name : resources.getFontNames()) {
                resources.getFont(name).getCOSObject().removeItem(COSName.TO_UNICODE);
            }
            out.reset();
            document.save(out);
        }
        return out.toByteArray();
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
