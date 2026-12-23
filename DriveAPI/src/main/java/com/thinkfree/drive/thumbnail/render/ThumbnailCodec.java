package com.thinkfree.drive.thumbnail.render;

import java.awt.Color;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;

/** 원본 파일 → JPEG. 메모리·시간 상한은 부르는 쪽(ThumbnailRenderer)이 프로세스 단위로 건다 */
class ThumbnailCodec {

    private static final float QUALITY = 0.8f;

    private final Map<String, SourceDecoder> decoders;

    ThumbnailCodec(long maxPixels) {
        this.decoders = Stream.of(new ImageDecoder(maxPixels), new PdfDecoder(maxPixels))
                .flatMap(d -> d.extensions().stream().map(ext -> Map.entry(ext, d)))
                .collect(Collectors.toUnmodifiableMap(Map.Entry::getKey, Map.Entry::getValue));
    }

    boolean supports(String ext) {
        return ext != null && decoders.containsKey(ext.toLowerCase(Locale.ROOT));
    }

    byte[] encode(Path file, String ext, int edge) throws Exception {
        return toJpeg(shrink(decoders.get(ext.toLowerCase(Locale.ROOT)).decode(file, edge), edge));
    }

    /** 긴 변을 맞춘다(키우지는 않는다). 투명한 곳은 흰색 */
    private static BufferedImage shrink(BufferedImage image, int edge) {
        double scale = Math.min(1.0, (double) edge / Math.max(image.getWidth(), image.getHeight()));
        int width = Math.max(1, (int) Math.round(image.getWidth() * scale));
        int height = Math.max(1, (int) Math.round(image.getHeight() * scale));
        var target = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        var graphics = target.createGraphics();
        try {
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            graphics.drawImage(image, 0, 0, width, height, Color.WHITE, null);
        } finally {
            graphics.dispose();
        }
        return target;
    }

    private static byte[] toJpeg(BufferedImage image) throws IOException {
        var writer = ImageIO.getImageWritersByFormatName("jpeg").next();
        var bytes = new ByteArrayOutputStream();
        try (var output = ImageIO.createImageOutputStream(bytes)) {
            var param = writer.getDefaultWriteParam();
            param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            param.setCompressionQuality(QUALITY);
            writer.setOutput(output);
            writer.write(null, new IIOImage(image, null, null), param);
        } finally {
            writer.dispose();
        }
        return bytes.toByteArray();
    }
}
