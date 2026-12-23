package com.thinkfree.drive.thumbnail.render;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.imageio.ImageIO;

/**
 * 썸네일 하나를 만들고 끝나는 프로세스의 진입점({@link ThumbnailRenderer} 가 띄운다). Spring 을 쓰지 않는다.
 * 인자: 원본, 결과 파일, 확장자, 긴 변, 픽셀 상한, 스스로 끝낼 시간(ms). 성공이면 결과 파일에 JPEG, {@link #UNAVAILABLE} 이면 사유를 쓴다.
 */
public final class ThumbnailRenderMain {

    static final int UNAVAILABLE = 10;
    private static final int TIMED_OUT = 11;

    private ThumbnailRenderMain() {}

    public static void main(String[] args) throws Exception {
        Path source = Path.of(args[0]);
        Path result = Path.of(args[1]);
        exitAfter(Long.parseLong(args[5]));
        ImageIO.setUseCache(false);
        byte[] output;
        int exit = 0;
        try {
            output = new ThumbnailCodec(Long.parseLong(args[4])).encode(source, args[2], Integer.parseInt(args[3]));
        } catch (Exception | StackOverflowError e) {
            String reason = e instanceof ThumbnailRenderException
                    ? e.getMessage()
                    : e.getClass().getSimpleName();
            output = reason.getBytes(StandardCharsets.UTF_8);
            exit = UNAVAILABLE;
        }
        Files.write(result, output); // 여기서 나는 오류는 디스크 문제 — 다른 종료 코드로 끝나 다시 시도된다
        System.exit(exit);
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
