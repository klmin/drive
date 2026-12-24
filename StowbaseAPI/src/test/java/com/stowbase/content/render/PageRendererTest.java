package com.stowbase.content.render;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.stowbase.content.docai.ocr.OcrFixtures;
import java.awt.image.BufferedImage;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.util.unit.DataSize;

class PageRendererTest {

    private final PageRenderer renderer =
            new PageRenderer(new RenderLimits(10_000, Duration.ofSeconds(60), DataSize.ofMegabytes(128)));

    @TempDir
    Path source;

    @TempDir
    Path output;

    @Test
    void 쪽마다_그림을_만든다() throws Exception {
        var pages = render(5, page(50), page(50), page(50));
        assertThat(pages.files()).hasSize(3);
        assertThat(pages.truncated()).isFalse();
    }

    @Test
    void 상한까지만_만들면_잘림이다() throws Exception {
        var pages = render(2, page(50), page(50), page(50));
        assertThat(pages.files()).hasSize(2);
        assertThat(pages.truncated()).isTrue();
        assertThat(pages.failure()).isNull();
    }

    @Test
    void 한_쪽만_만들어도_뒤에_쪽이_더_있으면_잘림이다() throws Exception {
        assertThat(render(1, page(50), page(50), page(50)).truncated()).isTrue();
        assertThat(render(1, page(50)).truncated()).isFalse();
    }

    /** 마지막 쪽이 첫 쪽을 다시 가리키는 파일 — 전체 쪽 수를 세면 끝나지 않는다 */
    @Test
    void 쪽_연결이_순환하는_TIFF_도_상한까지_만든다() throws Exception {
        byte[] tiff = OcrFixtures.tiff(page(50));
        var buffer = ByteBuffer.wrap(tiff).order(tiff[0] == 'I' ? ByteOrder.LITTLE_ENDIAN : ByteOrder.BIG_ENDIAN);
        int directory = buffer.getInt(4);
        buffer.putInt(directory + 2 + buffer.getShort(directory) * 12, directory);

        var pages = renderer.render(
                Files.write(source.resolve("source"), tiff), "tiff", new RenderSpec(PageFormat.PNG, 100, 1), output);

        assertThat(pages.files()).hasSize(1);
        assertThat(pages.truncated()).isTrue();
        assertThat(pages.failure()).isNull();
    }

    @Test
    void 도중에_실패하면_완성된_쪽까지_돌려준다() throws Exception {
        var pages = render(5, page(50), page(200), page(50));

        assertThat(pages.files()).hasSize(1).allMatch(Files::exists);
        assertThat(pages.truncated()).isTrue();
        assertThat(pages.failure()).hasMessage("TOO_MANY_PIXELS");
    }

    @Test
    void 첫_쪽부터_실패하면_만들_수_없다() {
        assertThatThrownBy(() -> render(5, page(200), page(50)))
                .isInstanceOf(RenderException.class)
                .hasMessage("TOO_MANY_PIXELS");
    }

    @Test
    void 너무_큰_그림을_빼고_그린_PDF_는_다_읽지_못한_것이다() throws Exception {
        Path file = Files.write(source.resolve("source"), OcrFixtures.scannedPdf("a", "b"));

        var pages = renderer.render(file, "pdf", new RenderSpec(PageFormat.PNG, 100, 5), output);

        assertThat(pages.files()).hasSize(2);
        assertThat(pages.truncated()).isTrue();
        assertThat(pages.failure()).hasMessage("TOO_MANY_PIXELS");
    }

    private RenderedPages render(int maxPages, BufferedImage... pages) throws Exception {
        Path file = Files.write(source.resolve("source"), OcrFixtures.tiff(pages));
        return renderer.render(file, "tiff", new RenderSpec(PageFormat.PNG, 100, maxPages), output);
    }

    private static BufferedImage page(int edge) {
        return new BufferedImage(edge, edge, BufferedImage.TYPE_BYTE_GRAY);
    }
}
