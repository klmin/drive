package com.stowbase.content.render;

import java.util.List;

/**
 * 무엇을 만들지.
 *
 * @param edge     긴 변 픽셀 — 작은 이미지를 키우지는 않는다
 * @param maxPages 앞에서부터 이만큼만
 * @param pages    이 쪽들만(1부터, PDF 만). 비어 있으면 모든 쪽
 */
public record RenderSpec(PageFormat format, int edge, int maxPages, List<Integer> pages) {

    public RenderSpec {
        pages = List.copyOf(pages);
    }

    public RenderSpec(PageFormat format, int edge, int maxPages) {
        this(format, edge, maxPages, List.of());
    }

    /** 이 쪽들만 — 상한도 이 안에서 센다 */
    public RenderSpec only(List<Integer> pages) {
        return new RenderSpec(format, edge, maxPages, pages);
    }
}
