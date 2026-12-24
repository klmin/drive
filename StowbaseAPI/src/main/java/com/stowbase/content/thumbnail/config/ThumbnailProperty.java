package com.stowbase.content.thumbnail.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.util.unit.DataSize;

/**
 * 썸네일 설정(stowbase.thumbnail.*, docs/design/thumbnail.md).
 *
 * @param maxEdge     긴 변 픽셀
 * @param maxFileSize 이보다 큰 원본은 만들지 않는다
 * @param maxPixels   이보다 큰 이미지는 풀지 않는다 — 작은 파일이 메모리를 다 쓰는 것(압축 폭탄)을 막는다
 * @param timeout     파일당 시간 상한 — 넘으면 프로세스를 끝낸다
 * @param maxHeap     파일 하나를 푸는 프로세스의 힙 상한
 */
@ConfigurationProperties("stowbase.thumbnail")
public record ThumbnailProperty(
        @DefaultValue("512") int maxEdge,
        @DefaultValue("50MB") DataSize maxFileSize,
        @DefaultValue("50000000") long maxPixels,
        @DefaultValue("30s") Duration timeout,
        @DefaultValue("512MB") DataSize maxHeap,
        @DefaultValue Worker worker,
        @DefaultValue Topic topic,
        @DefaultValue Retry retry) {

    /**
     * @param enabled     워커(컨슈머) — 같은 이미지로 워커를 따로 띄울 때 WAS 는 false
     * @param concurrency 토픽마다 동시에 만드는 수(WAS 당)
     */
    public record Worker(
            @DefaultValue("true") boolean enabled,
            @DefaultValue("1") int concurrency) {}

    public record Topic(
            @DefaultValue("6") int partitions,
            @DefaultValue("1") short replicas) {}

    /** 스토리지·DB 장애 재시도 — 넘으면 DLQ. 다음에 볼 때 다시 요청된다 */
    public record Retry(
            @DefaultValue("5") int attempts,
            @DefaultValue("1s") Duration initialInterval,
            @DefaultValue("60s") Duration maxInterval,
            @DefaultValue("3d") Duration dlqRetention) {}
}
