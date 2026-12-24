package com.stowbase.content.thumbnail.render;

import com.stowbase.content.render.PageFormat;
import com.stowbase.content.render.PageRenderer;
import com.stowbase.content.render.RenderException;
import com.stowbase.content.render.RenderLimits;
import com.stowbase.content.render.RenderSpec;
import com.stowbase.content.render.WorkDirectory;
import com.stowbase.content.thumbnail.config.ThumbnailProperty;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.springframework.stereotype.Component;

/** 원본 파일의 첫 쪽 → JPEG 썸네일 */
@Component
public class ThumbnailRenderer {

    public static final String CONTENT_TYPE = "image/jpeg";

    private final PageRenderer renderer;
    private final RenderSpec spec;

    public ThumbnailRenderer(ThumbnailProperty property) {
        this.renderer =
                new PageRenderer(new RenderLimits(property.maxPixels(), property.timeout(), property.maxHeap()));
        this.spec = new RenderSpec(PageFormat.JPEG, property.maxEdge(), 1);
    }

    public boolean supports(String ext) {
        return renderer.supports(ext);
    }

    public byte[] render(Path file, String ext) throws RenderException {
        try (var work = WorkDirectory.create("thumbnail-render-")) {
            return Files.readAllBytes(
                    renderer.render(file, ext, spec, work.path()).files().getFirst());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
