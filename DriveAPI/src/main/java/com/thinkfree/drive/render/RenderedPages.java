package com.thinkfree.drive.render;

import java.nio.file.Path;
import java.util.List;

/**
 * @param files     쪽 순서대로. 하나 이상
 * @param truncated 뒤쪽을 만들지 않았는지 — 쪽 상한을 넘었거나 도중에 실패했다
 * @param failure   도중에 실패했으면 그 이유. 없으면 null
 */
public record RenderedPages(List<Path> files, boolean truncated, RenderException failure) {

    public RenderedPages {
        files = List.copyOf(files);
    }
}
