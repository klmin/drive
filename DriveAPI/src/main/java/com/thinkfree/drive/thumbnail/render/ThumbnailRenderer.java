package com.thinkfree.drive.thumbnail.render;

import com.thinkfree.drive.thumbnail.config.ThumbnailProperty;
import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.springframework.stereotype.Component;
import org.springframework.util.FileSystemUtils;
import org.springframework.util.unit.DataSize;

/**
 * 원본 파일 → JPEG 썸네일. 원본은 믿을 수 없는 입력이라 파일마다 별도 프로세스에서 푼다 — 작은 파일이 메모리를 수 GB 로
 * 부풀리거나 끝나지 않아도 그 프로세스만 죽고, 시간이 넘으면 바로 끝낼 수 있다(스레드는 해석기가 무시하면 멈추지 못한다).
 */
@Component
public class ThumbnailRenderer {

    public static final String CONTENT_TYPE = "image/jpeg";

    /** -XX:+ExitOnOutOfMemoryError 의 종료 코드 */
    private static final int OUT_OF_MEMORY = 3;

    /** 보통은 여기서 끝낸다. WAS 가 먼저 죽으면 프로세스가 이만큼 더 있다가 스스로 끝난다 */
    private static final Duration SELF_EXIT_GRACE = Duration.ofSeconds(5);

    private static final Path SHELL = Path.of("/bin/sh");

    /**
     * 주소 공간 상한을 걸고 java 로 바뀐다 — JPEG 해석기는 힙 밖(네이티브)에서 메모리를 잡아 -Xmx 로 막히지 않는다.
     * 서버 메모리가 모자라면 WAS 보다 먼저 죽게 한다. 지원하지 않는 OS(개발용 macOS)에서는 상한 없이 돈다.
     */
    private static final String LIMITED_EXEC =
            "ulimit -v \"$1\"; echo 1000 > /proc/self/oom_score_adj; shift; exec \"$@\"";

    /** 힙 말고 JVM 이 쓰는 주소 공간(메타스페이스·코드·스레드·라이브러리)과 정상 이미지의 네이티브 몫 */
    private static final DataSize NON_HEAP = DataSize.ofMegabytes(1280);

    private final ThumbnailCodec codec;
    private final ThumbnailProperty property;
    private final List<String> launch;
    private final String classPath = absolute(System.getProperty("java.class.path"));

    public ThumbnailRenderer(ThumbnailProperty property) {
        this.property = property;
        this.codec = new ThumbnailCodec(property.maxPixels());
        this.launch = launchCommand(property);
    }

    public boolean supports(String ext) {
        return codec.supports(ext);
    }

    public byte[] render(Path file, String ext) throws ThumbnailRenderException {
        Path work = null;
        try {
            work = Files.createTempDirectory("thumbnail-render-");
            Path result = work.resolve("result");
            int exit = run(work, file, result, ext);
            return switch (exit) {
                case 0 -> Files.readAllBytes(result);
                case ThumbnailRenderMain.UNAVAILABLE -> throw new ThumbnailRenderException(Files.readString(result));
                case OUT_OF_MEMORY -> throw new ThumbnailRenderException("OUT_OF_MEMORY");
                default -> throw new ThumbnailProcessException(exit);
            };
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } finally {
            deleteQuietly(work);
        }
    }

    private int run(Path work, Path file, Path result, String ext) throws IOException, ThumbnailRenderException {
        var command = new ArrayList<>(launch);
        command.addAll(List.of(
                file.toAbsolutePath().toString(),
                result.toAbsolutePath().toString(),
                ext,
                String.valueOf(property.maxEdge()),
                String.valueOf(property.maxPixels()),
                String.valueOf(property.timeout().plus(SELF_EXIT_GRACE).toMillis())));
        var builder = new ProcessBuilder(command)
                .directory(work.toFile())
                .redirectErrorStream(true)
                .redirectOutput(ProcessBuilder.Redirect.DISCARD);
        // DB·스토리지 비밀값을 넘기지 않는다. 클래스 경로를 인자로 주면 운영 스크립트(env.sh)가 jar 이름으로 WAS 를 찾을 때 걸린다
        builder.environment().clear();
        builder.environment().put("CLASSPATH", classPath);
        builder.environment().put("MALLOC_ARENA_MAX", "1"); // 스레드마다 주소 공간을 미리 잡지 않게 — 상한에 걸린다
        Process process = builder.start();
        try {
            if (!process.waitFor(property.timeout().toMillis(), TimeUnit.MILLISECONDS)) {
                throw new ThumbnailRenderException("TIMEOUT");
            }
            return process.exitValue();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("thumbnail rendering interrupted", e);
        } finally {
            process.destroyForcibly();
        }
    }

    private static List<String> launchCommand(ThumbnailProperty property) {
        var command = new ArrayList<String>();
        if (Files.isExecutable(SHELL)) {
            long limitKilobytes = property.maxHeap().toKilobytes() + NON_HEAP.toKilobytes();
            command.addAll(List.of(SHELL.toString(), "-c", LIMITED_EXEC, "thumbnail", String.valueOf(limitKilobytes)));
        }
        command.addAll(List.of(
                Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                "-Xmx" + property.maxHeap().toMegabytes() + "m",
                "-XX:MaxMetaspaceSize=128m",
                "-XX:CompressedClassSpaceSize=64m",
                "-XX:+ExitOnOutOfMemoryError",
                "-XX:+UseSerialGC",
                "-XX:TieredStopAtLevel=1",
                "-Djava.awt.headless=true"));
        String main = ThumbnailRenderMain.class.getName();
        // 실행 jar 는 클래스가 jar 안의 jar 에 있어 Spring Boot 로더를 거친다
        if (ThumbnailRenderMain.class
                .getResource("ThumbnailRenderMain.class")
                .toString()
                .startsWith("jar:nested:")) {
            command.addAll(
                    List.of("-Dloader.main=" + main, "org.springframework.boot.loader.launch.PropertiesLauncher"));
        } else {
            command.add(main);
        }
        return List.copyOf(command);
    }

    /** 작업 폴더가 다르므로 상대 경로(java -jar drive.jar)를 절대 경로로 */
    private static String absolute(String classPath) {
        return String.join(
                File.pathSeparator,
                List.of(classPath.split(File.pathSeparator)).stream()
                        .map(entry -> Path.of(entry).toAbsolutePath().toString())
                        .toList());
    }

    private static void deleteQuietly(Path directory) {
        try {
            FileSystemUtils.deleteRecursively(directory);
        } catch (IOException e) {
            directory.toFile().deleteOnExit();
        }
    }
}
