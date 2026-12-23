package com.thinkfree.drive.thumbnail.service;

import com.thinkfree.drive.cleanup.storage.service.StorageDeletionService;
import com.thinkfree.drive.malware.exception.MalwareBlockedException;
import com.thinkfree.drive.storage.service.StorageService;
import com.thinkfree.drive.thumbnail.config.ThumbnailProperty;
import com.thinkfree.drive.thumbnail.model.ThumbnailStatus;
import com.thinkfree.drive.thumbnail.render.ThumbnailProcessException;
import com.thinkfree.drive.thumbnail.render.ThumbnailRenderException;
import com.thinkfree.drive.thumbnail.render.ThumbnailRenderer;
import com.thinkfree.drive.thumbnail.repository.ThumbnailRepository;
import com.thinkfree.drive.thumbnail.repository.ThumbnailRepository.Source;
import io.micrometer.core.instrument.MeterRegistry;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 썸네일 만들기(워커) — 이벤트가 아니라 지금 상태로 판단하므로 중복·역순으로 와도 결과가 같다.
 * <p>
 * 썸네일 객체는 상태 행을 잠근 채 원본이 남아 있는지 보고 올린다. 삭제 대기열은 그 행을 보고 썸네일을 지우므로, 원본이 언제
 * 지워지든 — 올리다 WAS 가 죽어도 — 썸네일만 남지 않는다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ThumbnailGenerator {

    /** 만들다 WAS 나 만드는 프로세스가 죽는 일을 이만큼 되풀이하면 포기한다 */
    static final int MAX_CRASHES = 3;

    /** 한 파일을 내려받아 만들고 올리기에 넉넉한 시간. 그 사이 WAS 가 죽으면 이 시간 뒤에 다시 만들 수 있다 */
    private static final Duration CLAIM = Duration.ofMinutes(2);

    private final ThumbnailRepository repository;
    private final ThumbnailRenderer renderer;
    private final ThumbnailStorage thumbnails;
    private final StorageService storageService;
    private final StorageDeletionService storageDeletionService;
    private final TransactionTemplate tx;
    private final ThumbnailProperty property;
    private final MeterRegistry meterRegistry;

    public void generate(int userSeq, long resourceSeq) {
        repository
                .findSource(userSeq, resourceSeq)
                .filter(source -> renderer.supports(source.ext()))
                .ifPresent(this::generate);
    }

    private void generate(Source source) {
        String key = source.storageKey();
        Instant now = Instant.now();
        Integer attempt =
                tx.execute(s -> repository.claim(key, now, now.plus(CLAIM)).orElse(null));
        if (attempt == null) {
            return; // 이미 끝났거나 다른 워커가 만드는 중
        }
        if (attempt > MAX_CRASHES) {
            unavailable(key, ThumbnailRepository.CRASHED);
            return;
        }
        try {
            create(source);
        } catch (RuntimeException e) {
            release(key, e);
            throw e;
        }
    }

    private void create(Source source) {
        String key = source.storageKey();
        try {
            byte[] image = render(source);
            finish(key, ThumbnailStatus.READY, null, () -> thumbnails.put(key, image));
        } catch (ThumbnailRenderException e) {
            unavailable(key, e.getMessage());
        } catch (MalwareBlockedException e) { // 감염 파일은 해석기에 넣지 않는다 — 재시도 대상도 아니다
            unavailable(key, "MALWARE");
        }
    }

    private byte[] render(Source source) throws ThumbnailRenderException {
        if (source.sizeByte() > property.maxFileSize().toBytes()) {
            throw new ThumbnailRenderException("TOO_LARGE");
        }
        Path file = null;
        try {
            file = Files.createTempFile("thumbnail-", null);
            try (var content = storageService.getFileData(source.storageKey()).content()) {
                Files.copy(content, file, StandardCopyOption.REPLACE_EXISTING);
            }
            return renderer.render(file, source.ext());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } finally {
            deleteQuietly(file);
        }
    }

    private void unavailable(String key, String reason) {
        log.info("[Thumbnail] unavailable: key={}, reason={}", key, reason);
        finish(key, ThumbnailStatus.UNAVAILABLE, reason, () -> {});
    }

    /** 행을 잠그고 끝낸다 — 그 사이 원본이 지워졌으면 행도 지우고, 다른 워커가 끝냈으면 그대로 둔다 */
    private void finish(String key, ThumbnailStatus status, String reason, Runnable store) {
        tx.executeWithoutResult(s -> {
            if (!repository.lockPending(key)) {
                return;
            }
            if (!isReferenced(key)) {
                storageDeletionService.registerThumbnails(List.of(key)); // 앞선 시도가 올린 객체가 있을 수 있다
                return;
            }
            store.run();
            repository.complete(key, status, reason, Instant.now());
        });
        meterRegistry
                .counter("drive.thumbnail.generated", "result", status.name().toLowerCase(Locale.ROOT))
                .increment();
    }

    private void release(String key, RuntimeException cause) {
        try {
            tx.executeWithoutResult(s -> {
                if (isReferenced(key)) {
                    repository.release(key, cause instanceof ThumbnailProcessException);
                } else {
                    storageDeletionService.registerThumbnails(List.of(key));
                }
            });
        } catch (RuntimeException e) {
            cause.addSuppressed(e);
        }
    }

    private boolean isReferenced(String key) {
        return storageDeletionService.findReferencedKeys(List.of(key)).contains(key);
    }

    private static void deleteQuietly(Path file) {
        if (file == null) {
            return;
        }
        try {
            Files.deleteIfExists(file);
        } catch (IOException e) {
            log.warn("[Thumbnail] temp file not deleted: {}", file, e);
        }
    }
}
