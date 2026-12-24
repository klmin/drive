package com.stowbase.content.render;

import java.time.Duration;
import org.springframework.util.unit.DataSize;

/**
 * 파일 하나를 푸는 프로세스의 상한.
 *
 * @param maxPixels 이보다 큰 이미지는 풀지 않는다
 * @param timeout   넘으면 프로세스를 끝낸다
 * @param maxHeap   힙 — 힙 밖 메모리 상한은 따로 더한다
 */
public record RenderLimits(long maxPixels, Duration timeout, DataSize maxHeap) {}
