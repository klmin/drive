package com.stowbase.platform.branding.enums;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class BrandingImageFormatTest {

    @Test
    void 그림은_내용으로_형식을_정한다() {
        assertThat(BrandingImageFormat.contentTypeOf(HexFormat.of().parseHex("89504e470d0a1a0a")))
                .isEqualTo("image/png");
        assertThat(BrandingImageFormat.contentTypeOf(HexFormat.of().parseHex("000001000100")))
                .isEqualTo("image/x-icon");
        assertThat(BrandingImageFormat.contentTypeOf(new byte[0])).isEqualTo("image/png");
    }

    @ParameterizedTest
    @ValueSource(strings = {"<svg/>", "\uFEFF<?xml version='1.0'?><svg/>", "\n <html><script>1</script></html>"})
    void 글로_된_파일은_HTML_이어도_SVG_로만_내보낸다(String content) {
        assertThat(BrandingImageFormat.contentTypeOf(content.getBytes(StandardCharsets.UTF_8)))
                .isEqualTo("image/svg+xml");
    }
}
