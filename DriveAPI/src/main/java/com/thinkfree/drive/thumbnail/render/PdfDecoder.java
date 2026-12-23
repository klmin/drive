package com.thinkfree.drive.thumbnail.render;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException;
import org.apache.pdfbox.pdmodel.graphics.image.PDImage;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.rendering.PageDrawer;
import org.apache.pdfbox.rendering.PageDrawerParameters;

/** PDF — 첫 쪽만 */
@Slf4j
@RequiredArgsConstructor
class PdfDecoder implements SourceDecoder {

    private final long maxPixels;

    @Override
    public Set<String> extensions() {
        return Set.of("pdf");
    }

    @Override
    public BufferedImage decode(Path file, int edge) throws Exception {
        try (PDDocument document = Loader.loadPDF(file.toFile())) {
            if (document.getNumberOfPages() == 0) {
                throw new ThumbnailRenderException("EMPTY");
            }
            var box = document.getPage(0).getCropBox();
            float longest = Math.max(box.getWidth(), box.getHeight());
            if (!(longest > 0)) {
                throw new ThumbnailRenderException("EMPTY");
            }
            var renderer = new BoundedRenderer(document);
            renderer.setSubsamplingAllowed(true);
            return renderer.renderImage(0, edge / longest, ImageType.RGB);
        } catch (InvalidPasswordException e) {
            throw new ThumbnailRenderException("ENCRYPTED", e);
        }
    }

    /** 쪽 안에 든 그림도 픽셀 상한을 지킨다 — 넘는 그림만 빼고 그린다 */
    private final class BoundedRenderer extends PDFRenderer {

        BoundedRenderer(PDDocument document) {
            super(document);
        }

        @Override
        protected PageDrawer createPageDrawer(PageDrawerParameters parameters) throws IOException {
            return new PageDrawer(parameters) {
                @Override
                public void drawImage(PDImage image) throws IOException {
                    if ((long) image.getWidth() * image.getHeight() > maxPixels) {
                        log.debug("[Thumbnail] oversized image in pdf skipped");
                        return;
                    }
                    super.drawImage(image);
                }
            };
        }
    }
}
