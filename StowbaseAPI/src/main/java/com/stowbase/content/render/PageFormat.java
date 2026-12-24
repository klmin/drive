package com.stowbase.content.render;

import java.awt.image.BufferedImage;
import lombok.RequiredArgsConstructor;

/** 쪽 그림의 형식 */
@RequiredArgsConstructor
public enum PageFormat {
    /** 화면에 보일 그림 */
    JPEG(BufferedImage.TYPE_INT_RGB),
    /** 글자를 읽을 그림 — 압축 얼룩이 없는 흑백 */
    PNG(BufferedImage.TYPE_BYTE_GRAY);

    final int imageType;
}
