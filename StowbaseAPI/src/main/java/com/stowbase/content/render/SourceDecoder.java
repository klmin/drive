package com.stowbase.content.render;

import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.util.Set;

/** 원본 → 대략 줄인 쪽 그림들. 형식을 더하려면 구현을 하나 더 등록한다 */
interface SourceDecoder {

    /** 소문자 확장자 */
    Set<String> extensions();

    /** 최종 긴 변(spec.edge)보다 작게만 줄이지 않으면 된다 */
    DecodedSource decode(Path file, RenderSpec spec, PageSink sink) throws Exception;

    /** 한 쪽씩 받는다 — 여러 쪽을 메모리에 함께 두지 않게 */
    @FunctionalInterface
    interface PageSink {
        void accept(BufferedImage page) throws Exception;
    }
}
