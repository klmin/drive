package com.stowbase.content.render;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.springframework.util.unit.DataSize;

/**
 * 믿을 수 없는 파일을 다루는 명령에 상한을 건다 — 셸이 상한을 걸고 그 명령으로 바뀐다.
 * 서버 메모리가 모자라면 WAS 보다 먼저 죽게 한다. 지원하지 않는 OS(개발용 macOS)에서는 상한 없이 돈다.
 */
public final class LimitedCommand {

    private static final Path SHELL = Path.of("/bin/sh");
    private static final String SCRIPT =
            "ulimit -v \"$1\"; ulimit -t \"$2\"; echo 1000 > /proc/self/oom_score_adj; shift 2; exec \"$@\"";

    private LimitedCommand() {}

    /**
     * @param addressSpace 주소 공간 — 네이티브 메모리까지 막는다
     * @param cpuTime      CPU 시간 — WAS 가 먼저 죽어 시간을 재 줄 곳이 없어도 끝난다
     */
    public static List<String> of(DataSize addressSpace, Duration cpuTime, List<String> command) {
        if (!Files.isExecutable(SHELL)) {
            return command;
        }
        var limited = new ArrayList<>(List.of(
                SHELL.toString(),
                "-c",
                SCRIPT,
                "limited",
                String.valueOf(addressSpace.toKilobytes()),
                String.valueOf(Math.max(1, cpuTime.toSeconds()))));
        limited.addAll(command);
        return List.copyOf(limited);
    }
}
