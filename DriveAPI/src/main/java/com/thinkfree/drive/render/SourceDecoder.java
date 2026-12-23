package com.thinkfree.drive.render;

import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.util.Set;

/** 원본 → 대략 줄인 쪽 그림들. 형식을 더하려면 구현을 하나 더 등록한다 */
interface SourceDecoder {

    /** 소문자 확장자 */
    Set<String> extensions();

    /**
     * @param edge     최종 긴 변 — 이보다 작게만 줄이지 않으면 된다
     * @param maxPages 앞에서부터 이만큼만
     * @return 원본의 전체 쪽 수
     */
    int decode(Path file, int edge, int maxPages, PageSink sink) throws Exception;

    /** 한 쪽씩 받는다 — 여러 쪽을 메모리에 함께 두지 않게 */
    @FunctionalInterface
    interface PageSink {
        void accept(BufferedImage page) throws Exception;
    }
}
