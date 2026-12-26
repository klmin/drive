package com.stowbase.content.docai.ocr;

import com.stowbase.content.docai.config.DocumentAiProperty;
import com.stowbase.content.docai.extract.ExtractedText;
import com.stowbase.content.docai.extract.ExtractionException;
import com.stowbase.content.docai.extract.ExtractionException.Reason;
import com.stowbase.content.docai.extract.TextExtractor;
import com.stowbase.content.render.PageFormat;
import com.stowbase.content.render.PageRenderer;
import com.stowbase.content.render.RenderException;
import com.stowbase.content.render.RenderLimits;
import com.stowbase.content.render.RenderProcessException;
import com.stowbase.content.render.RenderSpec;
import com.stowbase.content.render.RenderedPages;
import com.stowbase.content.render.WorkDirectory;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import lombok.extern.slf4j.Slf4j;

/**
 * 그림 속 글자 읽기 — 원본을 쪽 그림으로 풀고(격리 프로세스) 쪽마다 tesseract 로 읽는다.
 * 쪽 수·시간·글자 수 상한에 걸리면 실패가 아니라 거기까지 읽은 것을 잘림(truncated)으로 돌려준다.
 */
@Slf4j
public class OcrTextExtractor implements TextExtractor {

    private final DocumentAiProperty.Ocr property;
    private final int writeLimit;
    private final Tesseract engine;
    private final PageRenderer renderer;
    private final RenderSpec spec;
    private final boolean available;

    public OcrTextExtractor(DocumentAiProperty.Ocr property, int writeLimit) {
        this.property = property;
        this.writeLimit = writeLimit;
        this.engine = new Tesseract(property);
        this.renderer = new PageRenderer(
                new RenderLimits(property.maxPixels(), property.renderTimeout(), property.renderMaxHeap()));
        this.spec = new RenderSpec(PageFormat.PNG, property.maxEdge(), property.maxPages());
        this.available = property.enabled() && engine.available();
        if (property.enabled() && !available) {
            log.warn(
                    "[Ocr] '{}' with languages '{}' not found — scanned documents and images stay unsearchable",
                    property.command(),
                    property.languages());
        }
    }

    /** 이 서버가 이 형식의 그림 속 글자를 읽을 수 있는지 */
    public boolean supports(String ext) {
        return available && renderer.supports(ext);
    }

    /**
     * 글자가 없는 PDF 에서 읽을 쪽 — 찾은 쪽이 먼저고, 상한까지 남는 자리는 앞쪽부터 채운다(찾는 기준에 못 미친 쪽에도 글자가 있을 수 있다)
     *
     * @return 상한 안이라 다 읽으면 빈 목록
     */
    public List<Integer> choosePages(int total, List<Integer> found) {
        return total <= property.maxPages()
                ? List.of()
                : Stream.concat(found.stream(), IntStream.rangeClosed(1, total).boxed())
                        .distinct()
                        .limit(property.maxPages())
                        .sorted()
                        .toList();
    }

    /** 켰는데 엔진이 없는 서버인지 */
    boolean missing() {
        return property.enabled() && !available;
    }

    @Override
    public ExtractedText extract(Path file, String ext) throws ExtractionException {
        return extract(file, ext, List.of());
    }

    /** @param pages 이 쪽들만(1부터, PDF 만). 비어 있으면 모든 쪽 — 쪽 수 상한은 읽는 쪽만 센다 */
    public ExtractedText extract(Path file, String ext, List<Integer> pages) throws ExtractionException {
        long deadline = System.nanoTime() + property.timeout().toNanos();
        boolean morePages = pages.size() > property.maxPages();
        List<Integer> numbers = morePages ? pages.subList(0, property.maxPages()) : pages;
        try (var work = WorkDirectory.create("ocr-")) {
            var rendered = renderer.render(file, ext, spec.only(numbers), work.path());
            return read(rendered, numbers, morePages, deadline);
        } catch (RenderException e) {
            throw unreadable(e);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private ExtractedText read(RenderedPages pages, List<Integer> numbers, boolean morePages, long deadline)
            throws IOException, ExtractionException {
        var text = new StringBuilder();
        List<Integer> pageStarts = new ArrayList<>();
        boolean truncated = pages.truncated() || morePages;
        RenderProcessException crash = null;
        ExtractionException timeout = null;
        for (int i = 0; i < pages.files().size(); i++) {
            Path page = pages.files().get(i);
            while (!numbers.isEmpty() && pageStarts.size() < numbers.get(i) - 1) {
                pageStarts.add(text.length()); // 읽지 않는 쪽 — 뒤 쪽의 번호를 맞춘다
            }
            Optional<String> recognized;
            try {
                recognized = recognize(page, deadline);
            } catch (RenderProcessException e) { // 다시 해도 죽는다 — 그 쪽만 건너뛴다
                log.warn("[Ocr] page skipped: {}", page.getFileName(), e);
                crash = e;
                truncated = true;
                pageStarts.add(text.length());
                continue;
            }
            if (recognized.isEmpty()) {
                timeout = new ExtractionException(Reason.TIMEOUT, "exceeded " + property.timeout(), null);
                truncated = true;
                break;
            }
            pageStarts.add(text.length());
            text.append(recognized.get()).append('\n');
            if (text.length() > writeLimit) {
                text.setLength(writeLimit);
                truncated = true;
                break;
            }
        }
        if (text.toString().isBlank()) { // 다 읽어 보지 못했으면 "글자가 없다"고 할 수 없다
            if (crash != null) {
                throw crash;
            }
            if (timeout != null) {
                throw timeout;
            }
            if (pages.failure() != null) {
                throw unreadable(pages.failure());
            }
        }
        return new ExtractedText(text.toString(), pageStarts, truncated);
    }

    /** 죽으면 한 번 더 읽는다 — 서버가 잠깐 바빠 죽은 것이면 살아난다 */
    private Optional<String> recognize(Path page, long deadline) throws IOException {
        try {
            return engine.recognize(page, remaining(deadline));
        } catch (RenderProcessException e) {
            log.info("[Ocr] page crashed, reading once more: {}, {}", page.getFileName(), e.getMessage());
            return engine.recognize(page, remaining(deadline));
        }
    }

    private static Duration remaining(long deadline) {
        return Duration.ofNanos(Math.max(1, deadline - System.nanoTime()));
    }

    private static ExtractionException unreadable(RenderException e) {
        return new ExtractionException(reasonOf(e), e.getMessage(), e);
    }

    private static Reason reasonOf(RenderException e) {
        return switch (e.getMessage()) {
            case "TIMEOUT" -> Reason.TIMEOUT;
            case "ENCRYPTED" -> Reason.ENCRYPTED;
            default -> Reason.PARSE_ERROR;
        };
    }
}
