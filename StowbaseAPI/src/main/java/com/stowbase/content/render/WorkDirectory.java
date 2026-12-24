package com.stowbase.content.render;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.springframework.util.FileSystemUtils;

/** 파일 하나를 다루는 동안만 있는 폴더 */
public record WorkDirectory(Path path) implements AutoCloseable {

    public static WorkDirectory create(String prefix) throws IOException {
        return new WorkDirectory(Files.createTempDirectory(prefix));
    }

    @Override
    public void close() {
        try {
            FileSystemUtils.deleteRecursively(path);
        } catch (IOException e) {
            path.toFile().deleteOnExit();
        }
    }
}
