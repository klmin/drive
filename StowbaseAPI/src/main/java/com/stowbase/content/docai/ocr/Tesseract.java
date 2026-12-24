package com.stowbase.content.docai.ocr;

import com.stowbase.content.docai.config.DocumentAiProperty;
import com.stowbase.content.render.LimitedCommand;
import com.stowbase.content.render.RenderProcessException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/** tesseract 명령 — 쪽 그림 하나를 읽는다. 입력은 우리가 만든 PNG 뿐이다(원본은 {@code PageRenderer} 가 푼다) */
@Slf4j
@RequiredArgsConstructor
class Tesseract {

    /** 한 단으로 읽는다. 자동(3)은 넓은 자간을 단으로 오해해 한 줄(주민번호 등)을 갈라 놓는다 */
    private static final String PAGE_LAYOUT = "4";

    /** A4 를 {@code maxEdge} 로 그린 해상도에 가깝다. 주지 않으면 그림마다 추정해 결과가 흔들린다 */
    private static final String DPI = "200";

    /** 스레드 하나라 CPU 시간이 실제 시간을 넘지 않는다 — 시간 초과가 비정상 종료로 보이지 않게 CPU 상한은 늘 나중에 걸리게 한다 */
    private static final Duration CPU_MARGIN = Duration.ofSeconds(10);

    private static final Duration PROBE_TIMEOUT = Duration.ofSeconds(10);

    private final DocumentAiProperty.Ocr property;

    /** 명령과 언어 팩이 모두 있는지 */
    boolean available() {
        try {
            Path output = Files.createTempFile("ocr-probe-", null);
            try {
                Integer exit = run(
                                List.of(property.command(), "--list-langs"), output.getParent(), output, PROBE_TIMEOUT)
                        .orElse(null);
                Set<String> installed = Set.copyOf(Files.readAllLines(output, StandardCharsets.UTF_8));
                return exit != null
                        && exit == 0
                        && installed.containsAll(List.of(property.languages().split("\\+")));
            } finally {
                Files.deleteIfExists(output);
            }
        } catch (IOException | RuntimeException e) {
            log.debug("[Ocr] engine not available", e);
            return false;
        }
    }

    /**
     * @return 시간이 넘으면 empty
     * @throws RenderProcessException 엔진이 비정상으로 끝났다
     */
    Optional<String> recognize(Path page, Duration timeout) throws IOException {
        var command = List.of(
                property.command(),
                page.toString(),
                page.toString(), // 결과는 {이름}.tsv·{이름}.txt
                "-l",
                property.languages(),
                "--psm",
                PAGE_LAYOUT,
                "--dpi",
                DPI,
                "-c",
                "preserve_interword_spaces=1", // txt 에 원본의 띄어쓰기만 남긴다 — 없으면 한글이 음절마다 떨어진다
                "tsv",
                "txt");
        var exit = run(
                LimitedCommand.of(property.maxMemory(), timeout.plus(CPU_MARGIN), command),
                page.getParent(),
                null,
                timeout);
        if (exit.isEmpty()) {
            return Optional.empty();
        }
        if (exit.get() != 0) {
            throw new RenderProcessException(exit.get());
        }
        return Optional.of(TesseractTsv.toText(result(page, ".tsv"), result(page, ".txt"), property.minConfidence()));
    }

    private static String result(Path page, String suffix) throws IOException {
        return Files.readString(page.resolveSibling(page.getFileName() + suffix));
    }

    /** @return 종료 코드. 시간이 넘으면 empty */
    private static Optional<Integer> run(List<String> command, Path directory, Path output, Duration timeout)
            throws IOException {
        var builder = new ProcessBuilder(new ArrayList<>(command))
                .directory(directory.toFile())
                .redirectErrorStream(true)
                .redirectOutput(
                        output == null ? ProcessBuilder.Redirect.DISCARD : ProcessBuilder.Redirect.to(output.toFile()));
        // DB·스토리지 비밀값을 넘기지 않는다
        Map<String, String> environment = builder.environment();
        environment.keySet().retainAll(Set.of("PATH", "LD_LIBRARY_PATH", "TESSDATA_PREFIX"));
        environment.put("OMP_THREAD_LIMIT", "1"); // 여러 스레드가 서로 기다리느라 더 느리다 — 바쁜 서버에서 한 쪽 2초가 70초로 늘었다
        Process process = builder.start();
        try {
            return process.waitFor(timeout.toMillis(), TimeUnit.MILLISECONDS)
                    ? Optional.of(process.exitValue())
                    : Optional.empty();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("ocr interrupted", e);
        } finally {
            process.destroyForcibly();
        }
    }
}
