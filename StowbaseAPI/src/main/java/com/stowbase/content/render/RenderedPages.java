package com.stowbase.content.render;

import java.nio.file.Path;
import java.util.List;

/**
 * @param files     쪽 순서대로. 하나 이상
 * @param truncated 빠진 것이 있는지 — 쪽 상한을 넘었거나, 도중에 실패했거나, 쪽 안의 큰 그림을 뺐다
 * @param failure   도중에 실패했거나 그림을 뺐으면 그 이유. 없으면 null
 */
public record RenderedPages(List<Path> files, boolean truncated, RenderException failure) {

    public RenderedPages {
        files = List.copyOf(files);
    }
}
