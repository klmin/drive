package com.stowbase.content.render;

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;
import org.springframework.util.unit.DataSize;

/**
 * 원본 파일(이미지·PDF) → 쪽 그림. 원본은 믿을 수 없는 입력이라 파일마다 별도 프로세스에서 푼다 — 작은 파일이 메모리를 수 GB 로
 * 부풀리거나 끝나지 않아도 그 프로세스만 죽고, 시간이 넘으면 바로 끝낼 수 있다(스레드는 해석기가 무시하면 멈추지 못한다).
 */
public class PageRenderer {

    /** 풀 수 있는 형식(소문자 확장자) */
    public static final Set<String> EXTENSIONS = new PageCodec(0).extensions();

    /** -XX:+ExitOnOutOfMemoryError 의 종료 코드 */
    private static final int OUT_OF_MEMORY = 3;

    /** 보통은 여기서 끝낸다. WAS 가 먼저 죽으면 프로세스가 이만큼 더 있다가 스스로 끝난다 */
    private static final Duration SELF_EXIT_GRACE = Duration.ofSeconds(5);

    /** JVM 은 여러 스레드가 CPU 를 함께 쓰므로 시간 상한보다 넉넉히 */
    private static final int CPU_PER_WALL_TIME = 4;

    /** 힙 말고 JVM 이 쓰는 주소 공간(메타스페이스·코드·스레드·라이브러리)과 정상 이미지의 네이티브 몫 — JPEG 해석기는 힙 밖에서 메모리를 잡는다 */
    private static final DataSize NON_HEAP = DataSize.ofMegabytes(1280);

    private final RenderLimits limits;
    private final PageCodec codec;
    private final List<String> launch;
    private final String classPath = absolute(System.getProperty("java.class.path"));

    public PageRenderer(RenderLimits limits) {
        this.limits = limits;
        this.codec = new PageCodec(limits.maxPixels());
        this.launch = launchCommand(limits);
    }

    public boolean supports(String ext) {
        return codec.supports(ext);
    }

    /**
     * @param directory 쪽 그림을 둘 빈 폴더 — 지우는 것은 부르는 쪽
     * @return 도중에 실패했어도 완성된 쪽이 있으면 그것까지
     * @throws RenderException        이 내용으로는 한 쪽도 만들 수 없다
     * @throws RenderProcessException 프로세스가 죽었다
     */
    public RenderedPages render(Path file, String ext, RenderSpec spec, Path directory) throws RenderException {
        try {
            DecodedSource source = run(file, ext, spec, directory);
            return new RenderedPages(
                    completed(directory, spec),
                    source.morePages() || source.skipped() != null,
                    source.skipped() == null ? null : new RenderException(source.skipped()));
        } catch (RenderException e) {
            List<Path> completed = completed(directory, spec);
            if (completed.isEmpty()) {
                throw e;
            }
            return new RenderedPages(completed, true, e);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static List<Path> completed(Path directory, RenderSpec spec) {
        return IntStream.range(0, spec.maxPages())
                .mapToObj(page -> directory.resolve(PageCodec.fileName(page)))
                .takeWhile(Files::exists)
                .toList();
    }

    private DecodedSource run(Path file, String ext, RenderSpec spec, Path directory)
            throws IOException, RenderException {
        var command = new ArrayList<>(launch);
        command.addAll(List.of(
                file.toAbsolutePath().toString(),
                directory.toAbsolutePath().toString(),
                ext,
                spec.format().name(),
                String.valueOf(spec.edge()),
                String.valueOf(spec.maxPages()),
                String.valueOf(limits.maxPixels()),
                String.valueOf(limits.timeout().plus(SELF_EXIT_GRACE).toMillis()),
                RenderMain.format(spec.pages())));
        var builder = new ProcessBuilder(command)
                .directory(directory.toFile())
                .redirectErrorStream(true)
                .redirectOutput(ProcessBuilder.Redirect.DISCARD);
        // DB·스토리지 비밀값을 넘기지 않는다. 클래스 경로를 인자로 주면 운영 스크립트(env.sh)가 jar 이름으로 WAS 를 찾을 때 걸린다
        builder.environment().clear();
        builder.environment().put("CLASSPATH", classPath);
        builder.environment().put("MALLOC_ARENA_MAX", "1"); // 스레드마다 주소 공간을 미리 잡지 않게 — 상한에 걸린다
        Process process = builder.start();
        try {
            if (!process.waitFor(limits.timeout().toMillis(), TimeUnit.MILLISECONDS)) {
                throw new RenderException("TIMEOUT");
            }
            Path result = directory.resolve(RenderMain.RESULT);
            return switch (process.exitValue()) {
                case 0 -> DecodedSource.parse(Files.readString(result));
                case RenderMain.UNAVAILABLE -> throw new RenderException(Files.readString(result));
                case OUT_OF_MEMORY -> throw new RenderException("OUT_OF_MEMORY");
                default -> throw new RenderProcessException(process.exitValue());
            };
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("rendering interrupted", e);
        } finally {
            process.destroyForcibly();
        }
    }

    private static List<String> launchCommand(RenderLimits limits) {
        var java = new ArrayList<>(List.of(
                Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                "-Xmx" + limits.maxHeap().toMegabytes() + "m",
                "-XX:MaxMetaspaceSize=128m",
                "-XX:CompressedClassSpaceSize=64m",
                "-XX:+ExitOnOutOfMemoryError",
                "-XX:+UseSerialGC",
                "-XX:TieredStopAtLevel=1",
                "-Djava.awt.headless=true"));
        String main = RenderMain.class.getName();
        // 실행 jar 는 클래스가 jar 안의 jar 에 있어 Spring Boot 로더를 거친다
        if (RenderMain.class.getResource("RenderMain.class").toString().startsWith("jar:nested:")) {
            java.addAll(List.of("-Dloader.main=" + main, "org.springframework.boot.loader.launch.PropertiesLauncher"));
        } else {
            java.add(main);
        }
        return LimitedCommand.of(
                DataSize.ofBytes(limits.maxHeap().toBytes() + NON_HEAP.toBytes()),
                limits.timeout().plus(SELF_EXIT_GRACE).multipliedBy(CPU_PER_WALL_TIME),
                java);
    }

    /** 작업 폴더가 다르므로 상대 경로(java -jar stowbase.jar)를 절대 경로로 */
    private static String absolute(String classPath) {
        return String.join(
                File.pathSeparator,
                List.of(classPath.split(File.pathSeparator)).stream()
                        .map(entry -> Path.of(entry).toAbsolutePath().toString())
                        .toList());
    }
}
