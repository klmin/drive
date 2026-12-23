package com.thinkfree.drive.thumbnail.render;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.thinkfree.drive.thumbnail.config.ThumbnailProperty;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Arrays;
import java.util.Base64;
import java.util.HexFormat;
import java.util.zip.CRC32;
import java.util.zip.DeflaterOutputStream;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.encryption.AccessPermission;
import org.apache.pdfbox.pdmodel.encryption.StandardProtectionPolicy;
import org.apache.pdfbox.pdmodel.graphics.color.PDDeviceGray;
import org.apache.pdfbox.pdmodel.graphics.image.LosslessFactory;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.util.unit.DataSize;

class ThumbnailRendererTest {

    private static final int EDGE = 100;
    private static final long MAX_PIXELS = 1_000_000;
    /** 방향 6(시계 방향으로 90도 돌려 보기)만 든 APP1 조각 */
    private static final byte[] EXIF_ROTATE_90 = HexFormat.of()
            .parseHex("ffe10022457869660000" + "4d4d002a00000008" + "0001" + "011200030000000100060000" + "00000000");

    private final ThumbnailRenderer renderer = renderer(Duration.ofSeconds(30), 256);

    @TempDir
    Path dir;

    @Test
    void 긴_변을_맞춰_비율대로_줄인다() throws Exception {
        assertThat(render(image(800, 400, Color.RED, "png"), "PNG"))
                .returns(100, BufferedImage::getWidth)
                .returns(50, BufferedImage::getHeight);
    }

    @Test
    void 작은_그림은_키우지_않는다() throws Exception {
        assertThat(render(image(30, 20, Color.RED, "png"), "png")).returns(30, BufferedImage::getWidth);
    }

    @Test
    void 투명한_곳은_흰색이_된다() throws Exception {
        var thumbnail = render(image(50, 50, new Color(0, 0, 0, 0), "png"), "png");

        assertThat(new Color(thumbnail.getRGB(25, 25))).isEqualTo(Color.WHITE);
    }

    @Test
    void 사진의_EXIF_방향대로_세운다() throws Exception {
        // 왼쪽 빨강·오른쪽 파랑인 가로 사진 → 시계 방향 90도 → 위 빨강·아래 파랑인 세로 사진
        var landscape = new BufferedImage(400, 200, BufferedImage.TYPE_INT_RGB);
        fill(landscape, 0, 200, Color.RED);
        fill(landscape, 200, 200, Color.BLUE);

        var thumbnail = render(withExif(encode(landscape, "jpg")), "jpg");

        assertThat(thumbnail).returns(50, BufferedImage::getWidth).returns(100, BufferedImage::getHeight);
        assertThat(new Color(thumbnail.getRGB(25, 10)).getRed()).isGreaterThan(200);
        assertThat(new Color(thumbnail.getRGB(25, 90)).getBlue()).isGreaterThan(200);
    }

    @Test
    void WebP_를_읽는다() throws Exception {
        byte[] webp = Base64.getDecoder().decode("UklGRhoAAABXRUJQVlA4TA0AAAAvAAAAEAcQERGIiP4HAA==");

        assertThat(render(webp, "webp")).returns(1, BufferedImage::getWidth);
    }

    @Test
    void PDF_는_첫_쪽을_그린다() throws Exception {
        try (var pdf = new PDDocument()) {
            var first = new PDPage(new PDRectangle(300, 600));
            pdf.addPage(first);
            pdf.addPage(new PDPage(new PDRectangle(600, 300)));
            try (var content = new PDPageContentStream(pdf, first)) {
                content.setNonStrokingColor(Color.GREEN);
                content.addRect(0, 0, 300, 600);
                content.fill();
            }

            var thumbnail = render(bytes(pdf), "pdf");

            assertThat(thumbnail).returns(50, BufferedImage::getWidth).returns(100, BufferedImage::getHeight);
            assertThat(new Color(thumbnail.getRGB(25, 50)).getGreen()).isGreaterThan(200);
        }
    }

    @Test
    void PDF_안의_너무_큰_그림은_빼고_그린다() throws Exception {
        try (var pdf = new PDDocument()) {
            var page = new PDPage(new PDRectangle(100, 100));
            pdf.addPage(page);
            var huge = LosslessFactory.createFromImage(pdf, picture(1_100, 1_000, Color.RED));
            try (var content = new PDPageContentStream(pdf, page)) {
                content.drawImage(huge, 0, 0, 100, 100);
            }

            var thumbnail = render(bytes(pdf), "pdf");

            assertThat(new Color(thumbnail.getRGB(50, 50))).isEqualTo(Color.WHITE);
        }
    }

    @Test
    void 암호가_걸린_PDF_는_만들_수_없다() throws Exception {
        try (var pdf = new PDDocument()) {
            pdf.addPage(new PDPage());
            pdf.protect(new StandardProtectionPolicy("owner", "user", new AccessPermission()));

            assertUnavailable(bytes(pdf), "pdf", "ENCRYPTED");
        }
    }

    @Test
    void 픽셀이_너무_많거나_그림이_아니면_만들_수_없다() throws Exception {
        assertUnavailable(image(1_001, 1_000, Color.RED, "png"), "png", "TOO_MANY_PIXELS");
        assertUnavailable("not an image".getBytes(), "jpg", "UNKNOWN_FORMAT");
        byte[] cut = image(500, 500, Color.RED, "png");
        assertThatThrownBy(() -> render(Arrays.copyOf(cut, 60), "png")).isInstanceOf(ThumbnailRenderException.class);
        assertThatThrownBy(() -> render("%PDF-1.7 broken".getBytes(), "pdf"))
                .isInstanceOf(ThumbnailRenderException.class);
    }

    @Test
    void 메모리나_시간이_넘으면_프로세스만_죽고_만들_수_없음이_된다() throws Exception {
        Path bomb = Files.write(dir.resolve("bomb"), pngWithInflatedText(200 * 1024 * 1024));
        Path image = Files.write(dir.resolve("image"), image(10, 10, Color.RED, "png"));

        assertThatThrownBy(() -> renderer(Duration.ofSeconds(30), 64).render(bomb, "png"))
                .isInstanceOf(ThumbnailRenderException.class)
                .hasMessage("OUT_OF_MEMORY");
        assertThatThrownBy(() -> renderer(Duration.ofMillis(1), 64).render(image, "png"))
                .isInstanceOf(ThumbnailRenderException.class)
                .hasMessage("TIMEOUT");
    }

    @Test
    void PDF_안_JPEG_이_힙_밖에서_부풀면_그_그림만_빠진다() throws Exception {
        var thumbnail = render(pdfWithInflatedJpeg(), "pdf");

        assertThat(new Color(thumbnail.getRGB(50, 50))).isEqualTo(Color.WHITE); // 풀렸으면 검정
    }

    @Test
    void 지원하는_형식만_받는다() {
        assertThat(renderer.supports("PDF")).isTrue();
        assertThat(renderer.supports("svg")).isFalse();
        assertThat(renderer.supports("docx")).isFalse();
        assertThat(renderer.supports(null)).isFalse();
    }

    private static ThumbnailRenderer renderer(Duration timeout, int heapMegabytes) {
        return new ThumbnailRenderer(new ThumbnailProperty(
                EDGE,
                DataSize.ofMegabytes(1),
                MAX_PIXELS,
                timeout,
                DataSize.ofMegabytes(heapMegabytes),
                null,
                null,
                null));
    }

    /** 1×1 PNG 의 zTXt 조각이 풀리면 size 바이트가 되는 파일 */
    private static byte[] pngWithInflatedText(int size) throws Exception {
        byte[] png = image(1, 1, Color.RED, "png");
        var data = new ByteArrayOutputStream();
        data.writeBytes("zTXtComment\0\0".getBytes(StandardCharsets.ISO_8859_1));
        try (var deflater = new DeflaterOutputStream(data)) {
            byte[] zeros = new byte[1024 * 1024];
            for (int written = 0; written < size; written += zeros.length) {
                deflater.write(zeros);
            }
        }
        var crc = new CRC32();
        crc.update(data.toByteArray());
        var out = new ByteArrayOutputStream();
        int afterHeader = 8 + 25; // 서명 + IHDR
        out.write(png, 0, afterHeader);
        out.writeBytes(ByteBuffer.allocate(4).putInt(data.size() - 4).array());
        out.writeBytes(data.toByteArray());
        out.writeBytes(ByteBuffer.allocate(4).putInt((int) crc.getValue()).array());
        out.write(png, afterHeader, png.length - afterHeader);
        return out.toByteArray();
    }

    /** 사전에는 1000×1000, 실제 헤더는 40000×40000 인 검은 progressive JPEG — 해석기가 계수 배열(약 3GB)을 힙 밖에서 잡는다 */
    private static byte[] pdfWithInflatedJpeg() throws Exception {
        var out = new ByteArrayOutputStream();
        var writer = ImageIO.getImageWritersByFormatName("jpeg").next();
        try (var output = ImageIO.createImageOutputStream(out)) {
            var param = writer.getDefaultWriteParam();
            param.setProgressiveMode(ImageWriteParam.MODE_DEFAULT);
            writer.setOutput(output);
            writer.write(
                    null, new IIOImage(new BufferedImage(64, 64, BufferedImage.TYPE_BYTE_GRAY), null, null), param);
        }
        byte[] jpeg = out.toByteArray();
        for (int i = 0; i < jpeg.length - 9; i++) {
            if (jpeg[i] == (byte) 0xff && jpeg[i + 1] == (byte) 0xc2) { // SOF2: 길이(2) 정밀도(1) 높이(2) 너비(2)
                ByteBuffer.wrap(jpeg, i + 5, 4).putShort((short) 40_000).putShort((short) 40_000);
                break;
            }
        }
        try (var pdf = new PDDocument()) {
            var page = new PDPage(new PDRectangle(100, 100));
            pdf.addPage(page);
            var image = new PDImageXObject(
                    pdf, new ByteArrayInputStream(jpeg), COSName.DCT_DECODE, 1_000, 1_000, 8, PDDeviceGray.INSTANCE);
            try (var content = new PDPageContentStream(pdf, page)) {
                content.drawImage(image, 0, 0, 100, 100);
            }
            return bytes(pdf);
        }
    }

    private void assertUnavailable(byte[] source, String ext, String reason) {
        assertThatThrownBy(() -> render(source, ext))
                .isInstanceOf(ThumbnailRenderException.class)
                .hasMessage(reason);
    }

    private BufferedImage render(byte[] source, String ext) throws Exception {
        Path file = Files.write(dir.resolve("source"), source);
        return ImageIO.read(new ByteArrayInputStream(renderer.render(file, ext)));
    }

    private static byte[] image(int width, int height, Color color, String format) throws Exception {
        return encode(picture(width, height, color), format);
    }

    private static BufferedImage picture(int width, int height, Color color) {
        var image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        fill(image, 0, width, color);
        return image;
    }

    private static void fill(BufferedImage image, int x, int width, Color color) {
        var graphics = image.createGraphics();
        graphics.setColor(color);
        graphics.fillRect(x, 0, width, image.getHeight());
        graphics.dispose();
    }

    private static byte[] encode(BufferedImage image, String format) throws Exception {
        var out = new ByteArrayOutputStream();
        assertThat(ImageIO.write(image, format, out)).isTrue();
        return out.toByteArray();
    }

    /** SOI(2바이트) 바로 뒤에 EXIF 조각을 끼운다 */
    private static byte[] withExif(byte[] jpeg) {
        var out = new ByteArrayOutputStream();
        out.write(jpeg, 0, 2);
        out.writeBytes(EXIF_ROTATE_90);
        out.write(jpeg, 2, jpeg.length - 2);
        return out.toByteArray();
    }

    private static byte[] bytes(PDDocument pdf) throws Exception {
        var out = new ByteArrayOutputStream();
        pdf.save(out);
        return out.toByteArray();
    }
}
