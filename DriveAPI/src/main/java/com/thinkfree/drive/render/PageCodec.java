package com.thinkfree.drive.render;

import java.awt.Color;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;

/** 원본 파일 → 쪽 그림 파일. 메모리·시간 상한은 부르는 쪽(PageRenderer)이 프로세스 단위로 건다 */
class PageCodec {

    private static final float JPEG_QUALITY = 0.8f;

    private final Map<String, SourceDecoder> decoders;

    PageCodec(long maxPixels) {
        this.decoders = Stream.of(new ImageDecoder(maxPixels), new PdfDecoder(maxPixels))
                .flatMap(d -> d.extensions().stream().map(ext -> Map.entry(ext, d)))
                .collect(Collectors.toUnmodifiableMap(Map.Entry::getKey, Map.Entry::getValue));
    }

    boolean supports(String ext) {
        return ext != null && decoders.containsKey(ext.toLowerCase(Locale.ROOT));
    }

    Set<String> extensions() {
        return decoders.keySet();
    }

    /** @return 원본의 전체 쪽 수 */
    int write(Path file, String ext, RenderSpec spec, Path directory) throws Exception {
        var pages = new AtomicInteger();
        return decoders.get(ext.toLowerCase(Locale.ROOT)).decode(file, spec.edge(), spec.maxPages(), page -> {
            byte[] image = encode(shrink(page, spec), spec.format());
            Path target = directory.resolve(fileName(pages.getAndIncrement()));
            try { // 도중에 죽어도 덜 쓴 파일이 완성된 쪽으로 보이지 않게
                Path unfinished = Files.write(target.resolveSibling("unfinished"), image);
                Files.move(unfinished, target, StandardCopyOption.ATOMIC_MOVE);
            } catch (IOException e) {
                throw new UncheckedIOException(e); // 원본이 아니라 디스크 문제
            }
        });
    }

    /** 이름순이 쪽 순서가 되게 */
    static String fileName(int page) {
        return "page-%05d".formatted(page);
    }

    /** 긴 변을 맞춘다(키우지는 않는다). 투명한 곳은 흰색 */
    private static BufferedImage shrink(BufferedImage image, RenderSpec spec) {
        double scale = Math.min(1.0, (double) spec.edge() / Math.max(image.getWidth(), image.getHeight()));
        int width = Math.max(1, (int) Math.round(image.getWidth() * scale));
        int height = Math.max(1, (int) Math.round(image.getHeight() * scale));
        var target = new BufferedImage(width, height, spec.format().imageType);
        var graphics = target.createGraphics();
        try {
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            graphics.drawImage(image, 0, 0, width, height, Color.WHITE, null);
        } finally {
            graphics.dispose();
        }
        return target;
    }

    private static byte[] encode(BufferedImage image, PageFormat format) throws IOException {
        var writer = ImageIO.getImageWritersByFormatName(format.name()).next();
        var bytes = new ByteArrayOutputStream();
        try (var output = ImageIO.createImageOutputStream(bytes)) {
            var param = writer.getDefaultWriteParam();
            if (format == PageFormat.JPEG) {
                param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
                param.setCompressionQuality(JPEG_QUALITY);
            }
            writer.setOutput(output);
            writer.write(null, new IIOImage(image, null, null), param);
        } finally {
            writer.dispose();
        }
        return bytes.toByteArray();
    }
}
