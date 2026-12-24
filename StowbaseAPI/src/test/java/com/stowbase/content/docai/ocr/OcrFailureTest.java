package com.stowbase.content.docai.ocr;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.stowbase.content.docai.extract.ExtractionException;
import com.stowbase.content.render.RenderProcessException;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Duration;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

/** 엔진이 죽거나 끝나지 않을 때 — 쪽마다 정해진 대로 행동하는 가짜 명령을 쓴다 */
@DisabledOnOs(OS.WINDOWS)
class OcrFailureTest {

    private static final String TEXT = "ok";
    private static final String BLANK = "blank";
    private static final String CRASH = "crash";
    private static final String CRASH_ONCE = "crash-once";
    private static final String HANG = "hang";

    @TempDir
    Path dir;

    @Test
    void 일부_쪽에서만_죽으면_읽은_쪽을_남기고_잘림으로_둔다() throws Exception {
        var text = extractor(Duration.ofMinutes(1), TEXT, CRASH, TEXT).extract(pages(3), "tif");

        assertThat(text.text().lines()).containsExactly("page-00000", "page-00002");
        assertThat(text.pageAt(text.text().indexOf("page-00002"))).isEqualTo(3);
        assertThat(text.truncated()).isTrue();
    }

    @Test
    void 한_번_죽은_쪽은_다시_읽는다() throws Exception {
        var text = extractor(Duration.ofMinutes(1), TEXT, CRASH_ONCE).extract(pages(2), "tif");

        assertThat(text.text().lines()).containsExactly("page-00000", "page-00001");
        assertThat(text.truncated()).isFalse();
    }

    @Test
    void 모든_쪽에서_죽거나_나머지_쪽에_글자가_없으면_글자가_없다고_하지_않는다() throws Exception {
        assertThatThrownBy(() -> extractor(Duration.ofMinutes(1), CRASH, CRASH).extract(pages(2), "tif"))
                .isInstanceOf(RenderProcessException.class);
        assertThatThrownBy(() -> extractor(Duration.ofMinutes(1), BLANK, CRASH).extract(pages(2), "tif"))
                .isInstanceOf(RenderProcessException.class);
    }

    @Test
    void 몇_쪽_읽고_시간이_다_되면_읽은_쪽까지_남긴다() throws Exception {
        var text = extractor(Duration.ofSeconds(10), TEXT, HANG, TEXT).extract(pages(3), "tif");

        assertThat(text.text().lines()).containsExactly("page-00000");
        assertThat(text.truncated()).isTrue();
    }

    @Test
    void 글자를_얻기_전에_시간이_다_되면_시간_초과다() {
        assertThatThrownBy(() -> extractor(Duration.ofSeconds(10), BLANK, HANG).extract(pages(2), "tif"))
                .isInstanceOfSatisfying(
                        ExtractionException.class,
                        e -> assertThat(e.getReason()).isEqualTo(ExtractionException.Reason.TIMEOUT));
    }

    @Test
    void CPU_를_계속_써도_비정상_종료가_아니라_시간_초과로_끝난다() throws Exception {
        Path command = script("while :; do :; done");
        var engine = new Tesseract(OcrFixtures.property(command.toString(), 1, Duration.ofMinutes(1)));

        assertThat(engine.recognize(dir.resolve("page-00000"), Duration.ofMillis(2_900)))
                .isEmpty();
    }

    @Test
    void 엔진이_없으면_지원하지_않는다() {
        var extractor = new OcrTextExtractor(OcrFixtures.property("no-such-command", 1, Duration.ofMinutes(1)), 1_000);

        assertThat(extractor.missing()).isTrue();
        assertThat(extractor.supports("png")).isFalse();
    }

    private OcrTextExtractor extractor(Duration timeout, String... behaviors) throws Exception {
        var cases = new StringBuilder();
        for (int page = 0; page < behaviors.length; page++) {
            cases.append("*page-0000")
                    .append(page)
                    .append(") mode=")
                    .append(behaviors[page])
                    .append(" ;;\n");
        }
        Path command = script("""
                [ "$1" = --list-langs ] && { echo eng; echo kor; exit 0; }
                case "$1" in
                %sesac
                word=$(basename "$1")
                case "$mode" in
                crash) exit 139 ;;
                crash-once) [ -e "$0.crashed" ] || { touch "$0.crashed"; exit 139; } ;;
                hang) exec sleep 60 ;;
                blank) word= ;;
                esac
                printf '5\\t1\\t1\\t1\\t1\\t1\\t0\\t0\\t1\\t1\\t95\\t%%s\\n' "$word" > "$2.tsv"
                echo "$word" > "$2.txt"
                """.formatted(cases));
        return new OcrTextExtractor(OcrFixtures.property(command.toString(), 10, timeout), 1_000);
    }

    private Path script(String body) throws Exception {
        Path script = Files.writeString(Files.createTempFile(dir, "engine", ".sh"), "#!/bin/sh\n" + body);
        return Files.setPosixFilePermissions(script, PosixFilePermissions.fromString("rwx------"));
    }

    private Path pages(int count) throws Exception {
        var pages = IntStream.range(0, count)
                .mapToObj(i -> new BufferedImage(20, 20, BufferedImage.TYPE_BYTE_GRAY))
                .toArray(BufferedImage[]::new);
        return Files.write(dir.resolve("source"), OcrFixtures.tiff(pages));
    }
}
