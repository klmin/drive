package com.stowbase.content.render;

/**
 * 무엇을 만들지.
 *
 * @param edge     긴 변 픽셀 — 작은 이미지를 키우지는 않는다
 * @param maxPages 앞에서부터 이만큼만
 */
public record RenderSpec(PageFormat format, int edge, int maxPages) {}
