package com.thinkfree.drive.thumbnail.render;

import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.util.Set;

/** 원본 → 대략 줄인 그림. 형식을 더하려면 구현을 하나 더 등록한다 */
interface SourceDecoder {

    /** 소문자 확장자 */
    Set<String> extensions();

    /** @param edge 최종 긴 변 — 이보다 작게만 줄이지 않으면 된다 */
    BufferedImage decode(Path file, int edge) throws Exception;
}
