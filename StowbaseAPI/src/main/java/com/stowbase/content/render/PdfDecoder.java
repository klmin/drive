package com.stowbase.content.render;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException;
import org.apache.pdfbox.pdmodel.graphics.image.PDImage;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.rendering.PageDrawer;
import org.apache.pdfbox.rendering.PageDrawerParameters;

/** PDF — 쪽마다 하나 */
@RequiredArgsConstructor
class PdfDecoder implements SourceDecoder {

    private final long maxPixels;

    @Override
    public Set<String> extensions() {
        return Set.of("pdf");
    }

    @Override
    public DecodedSource decode(Path file, int edge, int maxPages, PageSink sink) throws Exception {
        try (PDDocument document = Loader.loadPDF(file.toFile())) {
            int total = document.getNumberOfPages();
            if (total == 0) {
                throw new RenderException("EMPTY");
            }
            var renderer = new BoundedRenderer(document);
            renderer.setSubsamplingAllowed(true);
            for (int page = 0; page < Math.min(total, maxPages); page++) {
                var box = document.getPage(page).getCropBox();
                float longest = Math.max(box.getWidth(), box.getHeight());
                if (!(longest > 0)) {
                    throw new RenderException("EMPTY");
                }
                sink.accept(renderer.renderImage(page, edge / longest, ImageType.RGB));
            }
            return new DecodedSource(total > maxPages, renderer.skipped ? RenderException.TOO_MANY_PIXELS : null);
        } catch (InvalidPasswordException e) {
            throw new RenderException("ENCRYPTED", e);
        }
    }

    /** 쪽 안에 든 그림도 픽셀 상한을 지킨다 — 넘는 그림만 빼고 그린다 */
    private final class BoundedRenderer extends PDFRenderer {

        private boolean skipped;

        BoundedRenderer(PDDocument document) {
            super(document);
        }

        @Override
        protected PageDrawer createPageDrawer(PageDrawerParameters parameters) throws IOException {
            return new PageDrawer(parameters) {
                @Override
                public void drawImage(PDImage image) throws IOException {
                    if ((long) image.getWidth() * image.getHeight() > maxPixels) {
                        skipped = true;
                        return;
                    }
                    super.drawImage(image);
                }
            };
        }
    }
}
