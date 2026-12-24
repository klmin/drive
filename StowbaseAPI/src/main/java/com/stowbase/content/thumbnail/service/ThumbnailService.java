package com.stowbase.content.thumbnail.service;

import com.stowbase.common.outbox.model.OutboxEvent;
import com.stowbase.common.outbox.service.OutboxAppender;
import com.stowbase.content.thumbnail.model.Thumbnail;
import com.stowbase.content.thumbnail.model.ThumbnailStatus;
import com.stowbase.content.thumbnail.render.ThumbnailRenderer;
import com.stowbase.content.thumbnail.repository.ThumbnailRepository;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/** 썸네일 조회 — 없으면 만들기를 요청한다(도입 전에 올린 파일도 처음 볼 때 만들어진다). 권한은 부르는 쪽이 확인한다 */
@Service
@RequiredArgsConstructor
public class ThumbnailService {

    /** 요청한 지 이만큼 지나도 끝나지 않았으면 다시 요청한다 */
    private static final Duration STALE_AFTER = Duration.ofMinutes(10);

    /** 만들다 죽기를 되풀이해 포기한 파일을 다시 해 보는 간격 — 서버 장애 때 포기한 정상 파일이 돌아온다 */
    private static final Duration RETRY_CRASHED_AFTER = Duration.ofDays(1);

    private final ThumbnailRepository repository;
    private final ThumbnailRenderer renderer;
    private final ThumbnailStorage thumbnails;
    private final OutboxAppender outboxAppender;
    private final TransactionTemplate tx;

    public Thumbnail find(int userSeq, long resourceSeq, String storageKey, String ext) {
        if (storageKey == null || !renderer.supports(ext)) {
            return Thumbnail.UNAVAILABLE;
        }
        Instant now = Instant.now();
        var status = repository.findStatus(storageKey, now.minus(RETRY_CRASHED_AFTER));
        return switch (status.orElse(ThumbnailStatus.PENDING)) {
            case READY -> Thumbnail.ready(thumbnails.get(storageKey), etagOf(storageKey));
            case UNAVAILABLE -> Thumbnail.UNAVAILABLE;
            case PENDING -> {
                request(userSeq, resourceSeq, storageKey, now);
                yield Thumbnail.PENDING;
            }
        };
    }

    private void request(int userSeq, long resourceSeq, String storageKey, Instant now) {
        tx.executeWithoutResult(s -> {
            if (repository.markRequested(storageKey, now.minus(STALE_AFTER), now.minus(RETRY_CRASHED_AFTER), now)) {
                outboxAppender.append(OutboxEvent.thumbnailRequested(userSeq, resourceSeq));
            }
        });
    }

    /** 내용이 바뀌면 key 가 바뀐다. key 자체는 드러내지 않는다 */
    private static String etagOf(String storageKey) {
        return '"'
                + UUID.nameUUIDFromBytes(storageKey.getBytes(StandardCharsets.UTF_8))
                        .toString()
                + '"';
    }
}
