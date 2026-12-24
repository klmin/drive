package com.stowbase.content.thumbnail.service;

import com.stowbase.content.thumbnail.render.ThumbnailRenderer;
import com.stowbase.drive.storage.service.StorageService;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** 썸네일 객체 — 사용자 폴더({userSeq}/…) 밖에 두어 사용량·원본 정리와 섞이지 않게 한다 */
@Component
@RequiredArgsConstructor
public class ThumbnailStorage {

    private static final String PREFIX = "thumbnail/";

    private final StorageService storageService;

    public static String keyOf(String sourceKey) {
        return PREFIX + sourceKey;
    }

    void put(String sourceKey, byte[] image) {
        storageService.putObject(
                keyOf(sourceKey), ThumbnailRenderer.CONTENT_TYPE, new ByteArrayInputStream(image), image.length);
    }

    byte[] get(String sourceKey) {
        try (var content = storageService.getFileData(keyOf(sourceKey)).content()) {
            return content.readAllBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
