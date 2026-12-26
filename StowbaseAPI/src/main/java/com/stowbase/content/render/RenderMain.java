package com.stowbase.content.render;

import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;
import javax.imageio.ImageIO;

/**
 * 원본 하나를 쪽 그림으로 풀고 끝나는 프로세스의 진입점({@link PageRenderer} 가 띄운다). Spring 을 쓰지 않는다.
 * 인자: 원본, 결과 폴더, 확장자, 형식, 긴 변, 쪽 상한, 픽셀 상한, 스스로 끝낼 시간(ms), 읽을 쪽({@link #format}).
 * 결과 폴더의 {@link #RESULT} 에 {@link DecodedSource} 를, {@link #UNAVAILABLE} 로 끝나면 사유를 쓴다.
 */
public final class RenderMain {

    static final String RESULT = "result";
    static final int UNAVAILABLE = 10;
    private static final int TIMED_OUT = 11;

    private RenderMain() {}

    public static void main(String[] args) throws Exception {
        Path source = Path.of(args[0]);
        Path directory = Path.of(args[1]);
        var spec = new RenderSpec(
                PageFormat.valueOf(args[3]), Integer.parseInt(args[4]), Integer.parseInt(args[5]), pages(args[8]));
        exitAfter(Long.parseLong(args[7]));
        ImageIO.setUseCache(false);
        String output;
        int exit = 0;
        try {
            output = new PageCodec(Long.parseLong(args[6]))
                    .write(source, args[2], spec, directory)
                    .format();
        } catch (UncheckedIOException e) {
            throw e; // 디스크 문제 — 다른 종료 코드로 끝나 다시 시도된다
        } catch (Exception | StackOverflowError e) {
            output =
                    e instanceof RenderException ? e.getMessage() : e.getClass().getSimpleName();
            exit = UNAVAILABLE;
        }
        Files.writeString(directory.resolve(RESULT), output);
        System.exit(exit);
    }

    static String format(List<Integer> pages) {
        return pages.stream().map(String::valueOf).collect(Collectors.joining(","));
    }

    private static List<Integer> pages(String text) {
        return text.isEmpty()
                ? List.of()
                : Arrays.stream(text.split(",")).map(Integer::valueOf).toList();
    }

    private static void exitAfter(long millis) {
        Thread.ofPlatform().daemon(true).start(() -> {
            try {
                Thread.sleep(millis);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            Runtime.getRuntime().halt(TIMED_OUT);
        });
    }
}
