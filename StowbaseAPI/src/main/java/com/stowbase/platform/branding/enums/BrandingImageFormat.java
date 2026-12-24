package com.stowbase.platform.branding.enums;

import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import org.springframework.http.HttpHeaders;

/** 올린 브랜딩 이미지의 형식 — 올린 사람이 보낸 Content-Type 은 믿지 않고 내용으로 정한다 */
public final class BrandingImageFormat {

    private static final String ICO = "00000100";

    private static final String SCRIPT_BLOCKING_POLICY =
            "default-src 'none'; img-src data:; font-src data:; style-src 'unsafe-inline'; sandbox";

    private BrandingImageFormat() {}

    /** 알 수 없으면 image/png — 무엇이 들어 있어도 문서로 열리지 않는다 */
    public static String contentTypeOf(byte[] data) {
        if (HexFormat.of().formatHex(data, 0, Math.min(4, data.length)).equals(ICO)) {
            return "image/x-icon";
        }
        String head = new String(data, 0, Math.min(64, data.length), StandardCharsets.UTF_8);
        return head.replace("\uFEFF", "").stripLeading().startsWith("<") ? "image/svg+xml" : "image/png";
    }

    /** SVG 를 주소로 바로 열어도 스크립트가 돌지 않게 — SVG 가 품은 그림·글꼴(data:)은 그대로 보인다 */
    public static void secure(HttpHeaders headers) {
        headers.set("X-Content-Type-Options", "nosniff");
        headers.set("Content-Security-Policy", SCRIPT_BLOCKING_POLICY);
    }
}
