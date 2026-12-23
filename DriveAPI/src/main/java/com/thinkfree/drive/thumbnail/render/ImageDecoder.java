package com.thinkfree.drive.thumbnail.render;

import com.drew.imaging.ImageMetadataReader;
import com.drew.metadata.exif.ExifIFD0Directory;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.util.Set;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import lombok.RequiredArgsConstructor;

/** 이미지 — 크기를 먼저 보고, 줄여서 읽는다. 형식은 확장자가 아니라 내용으로 정해진다 */
@RequiredArgsConstructor
class ImageDecoder implements SourceDecoder {

    private final long maxPixels;

    @Override
    public Set<String> extensions() {
        return Set.of("jpg", "jpeg", "png", "gif", "bmp", "webp", "tif", "tiff");
    }

    @Override
    public BufferedImage decode(Path file, int edge) throws Exception {
        return upright(read(file, edge), orientation(file));
    }

    private BufferedImage read(Path file, int edge) throws Exception {
        try (var input = ImageIO.createImageInputStream(file.toFile())) {
            var readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) {
                throw new ThumbnailRenderException("UNKNOWN_FORMAT");
            }
            ImageReader reader = readers.next();
            try {
                reader.setInput(input, true, true);
                int width = reader.getWidth(0);
                int height = reader.getHeight(0);
                if ((long) width * height > maxPixels) {
                    throw new ThumbnailRenderException("TOO_MANY_PIXELS");
                }
                // 최종 크기의 두 배까지만 건너뛰며 읽고, 나머지는 부드럽게 줄인다
                int step = Math.max(1, Math.max(width, height) / (edge * 2));
                var param = reader.getDefaultReadParam();
                param.setSourceSubsampling(step, step, 0, 0);
                return reader.read(0, param);
            } finally {
                reader.dispose();
            }
        }
    }

    /** EXIF 방향(1~8). 없거나 읽지 못하면 그대로 */
    private static int orientation(Path file) {
        try {
            var exif = ImageMetadataReader.readMetadata(file.toFile()).getFirstDirectoryOfType(ExifIFD0Directory.class);
            Integer value = exif == null ? null : exif.getInteger(ExifIFD0Directory.TAG_ORIENTATION);
            return value == null ? 1 : value;
        } catch (Exception e) {
            return 1;
        }
    }

    private static BufferedImage upright(BufferedImage image, int orientation) {
        int w = image.getWidth();
        int h = image.getHeight();
        AffineTransform transform = switch (orientation) {
            case 2 -> new AffineTransform(-1, 0, 0, 1, w, 0);
            case 3 -> new AffineTransform(-1, 0, 0, -1, w, h);
            case 4 -> new AffineTransform(1, 0, 0, -1, 0, h);
            case 5 -> new AffineTransform(0, 1, 1, 0, 0, 0);
            case 6 -> new AffineTransform(0, 1, -1, 0, h, 0);
            case 7 -> new AffineTransform(0, -1, -1, 0, h, w);
            case 8 -> new AffineTransform(0, -1, 1, 0, 0, w);
            default -> null;
        };
        if (transform == null) {
            return image;
        }
        boolean swapped = orientation >= 5;
        var target = new BufferedImage(swapped ? h : w, swapped ? w : h, BufferedImage.TYPE_INT_ARGB);
        var graphics = target.createGraphics();
        try {
            graphics.drawImage(image, transform, null);
        } finally {
            graphics.dispose();
        }
        return target;
    }
}
