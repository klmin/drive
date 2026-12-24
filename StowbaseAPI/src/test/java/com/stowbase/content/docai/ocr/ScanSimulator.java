package com.stowbase.content.docai.ocr;

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.awt.image.ConvolveOp;
import java.awt.image.Kernel;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.List;
import java.util.Random;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.graphics.image.JPEGFactory;

/** 글을 A4 종이에 그린 뒤 스캔한 것처럼 망가뜨려 PDF 로 만든다. 같은 입력이면 늘 같은 그림이다 */
final class ScanSimulator {

    private static final int PAPER_DPI = 300;
    private static final int POINTS_PER_INCH = 72;
    private static final int MARGIN = PAPER_DPI; // 1인치
    private static final float LINE_SPACING = 1.7f;

    private ScanSimulator() {}

    /**
     * @param degrees 종이가 기울어진 각도
     * @param blur    초점 흐림(가우시안 표준편차, 200dpi 화소 기준)
     * @param noise   명암 잡음(표준편차, 0~255)
     * @param dpi     스캔 해상도
     * @param quality JPEG 품질
     */
    record Condition(String name, double degrees, double blur, double noise, int dpi, float quality) {

        static Condition clean(String name) {
            return new Condition(name, 0, 0, 0, 200, 0.9f);
        }

        Condition tilted(double value) {
            return new Condition(name, value, blur, noise, dpi, quality);
        }

        Condition blurred(double value) {
            return new Condition(name, degrees, value, noise, dpi, quality);
        }

        Condition noisy(double value) {
            return new Condition(name, degrees, blur, value, dpi, quality);
        }

        Condition at(int value) {
            return new Condition(name, degrees, blur, noise, value, quality);
        }

        Condition compressed(float value) {
            return new Condition(name, degrees, blur, noise, dpi, value);
        }
    }

    static byte[] scan(List<String> lines, Font font, Condition condition) throws IOException {
        BufferedImage scanned = digitize(paper(lines, font), condition);
        scanned = blur(scanned, condition.blur() * condition.dpi() / 200);
        addNoise(scanned, condition.noise());
        return pdf(scanned, condition.quality());
    }

    private static BufferedImage paper(List<String> lines, Font font) {
        BufferedImage image = blank(PAPER_DPI);
        Graphics2D graphics = graphics(image);
        graphics.setColor(Color.BLACK);
        graphics.setFont(font.deriveFont(font.getSize2D() * PAPER_DPI / POINTS_PER_INCH));
        int lineHeight = Math.round(graphics.getFont().getSize2D() * LINE_SPACING);
        int bottom = MARGIN + lineHeight * lines.size();
        for (int i = 0; i < lines.size(); i++) {
            int right = MARGIN + graphics.getFontMetrics().stringWidth(lines.get(i));
            if (right > image.getWidth() || bottom > image.getHeight()) {
                throw new IllegalArgumentException("종이를 벗어난다: " + lines.get(i));
            }
            graphics.drawString(lines.get(i), MARGIN, MARGIN + lineHeight * (i + 1));
        }
        graphics.dispose();
        return image;
    }

    /** 기울어진 종이를 스캔 해상도로 읽는다 */
    private static BufferedImage digitize(BufferedImage paper, Condition condition) {
        BufferedImage image = blank(condition.dpi());
        double scale = (double) condition.dpi() / PAPER_DPI;
        var transform = AffineTransform.getScaleInstance(scale, scale);
        transform.rotate(Math.toRadians(condition.degrees()), paper.getWidth() / 2.0, paper.getHeight() / 2.0);
        // 줄이기 전에 흐려야 화소를 건너뛰지 않고 센서처럼 평균을 읽는다
        BufferedImage averaged = blur(paper, scale < 1 ? 0.4 / scale : 0);
        Graphics2D graphics = graphics(image);
        graphics.drawImage(averaged, transform, null);
        graphics.dispose();
        return image;
    }

    private static BufferedImage blur(BufferedImage image, double sigma) {
        if (sigma <= 0) {
            return image;
        }
        int radius = (int) Math.ceil(sigma * 3);
        float[] weights = new float[2 * radius + 1];
        float sum = 0;
        for (int i = -radius; i <= radius; i++) {
            weights[i + radius] = (float) Math.exp(-i * i / (2 * sigma * sigma));
            sum += weights[i + radius];
        }
        for (int i = 0; i < weights.length; i++) {
            weights[i] /= sum;
        }
        var horizontal = new ConvolveOp(new Kernel(weights.length, 1, weights), ConvolveOp.EDGE_NO_OP, null);
        var vertical = new ConvolveOp(new Kernel(1, weights.length, weights), ConvolveOp.EDGE_NO_OP, null);
        return vertical.filter(horizontal.filter(image, null), null);
    }

    private static void addNoise(BufferedImage image, double sigma) {
        if (sigma <= 0) {
            return;
        }
        var random = new Random(1);
        var raster = image.getRaster();
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                long value = Math.round(raster.getSample(x, y, 0) + random.nextGaussian() * sigma);
                raster.setSample(x, y, 0, (int) Math.clamp(value, 0, 255));
            }
        }
    }

    private static byte[] pdf(BufferedImage image, float quality) throws IOException {
        try (var document = new PDDocument()) {
            var page = new PDPage(PDRectangle.A4);
            document.addPage(page);
            try (var content = new PDPageContentStream(document, page)) {
                content.drawImage(
                        JPEGFactory.createFromImage(document, image, quality),
                        0,
                        0,
                        PDRectangle.A4.getWidth(),
                        PDRectangle.A4.getHeight());
            }
            var out = new ByteArrayOutputStream();
            document.save(out);
            return out.toByteArray();
        }
    }

    private static BufferedImage blank(int dpi) {
        var image = new BufferedImage(
                Math.round(PDRectangle.A4.getWidth() * dpi / POINTS_PER_INCH),
                Math.round(PDRectangle.A4.getHeight() * dpi / POINTS_PER_INCH),
                BufferedImage.TYPE_BYTE_GRAY);
        Graphics2D graphics = image.createGraphics();
        graphics.setColor(Color.WHITE);
        graphics.fillRect(0, 0, image.getWidth(), image.getHeight());
        graphics.dispose();
        return image;
    }

    private static Graphics2D graphics(BufferedImage image) {
        Graphics2D graphics = image.createGraphics();
        graphics.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        return graphics;
    }
}
