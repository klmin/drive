package com.stowbase.platform.adapter.in.web.open.branding.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.stowbase.common.filter.FrameAncestorsFilter;
import com.stowbase.platform.adapter.in.web.open.branding.response.BrandingImageResponse;
import com.stowbase.platform.adapter.in.web.open.branding.usecase.BrandingImageUseCase;
import com.stowbase.platform.branding.converter.BrandingImageTypeConverter;
import java.util.List;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;
import org.springframework.format.support.DefaultFormattingConversionService;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class BrandingImageSecurityHeaderTest {

    @Test
    void 누구나_여는_주소라_올린_SVG_의_스크립트를_막는다() throws Exception {
        var useCase = mock(BrandingImageUseCase.class);
        when(useCase.getImage(any(), any()))
                .thenReturn(new BrandingImageResponse("<svg/>".getBytes(), "image/svg+xml", 6, "\"1\"", false));
        var conversion = new DefaultFormattingConversionService();
        conversion.addConverter(new BrandingImageTypeConverter());

        MockMvcBuilders.standaloneSetup(new BrandingImageController(useCase))
                .setConversionService(conversion)
                .addFilters(new FrameAncestorsFilter(List.of()))
                .build()
                .perform(get("/branding/images/logo-image"))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().stringValues(
                                "Content-Security-Policy",
                                Matchers.hasItem(Matchers.allOf(
                                        Matchers.containsString("default-src 'none'"),
                                        Matchers.containsString("sandbox")))));
    }
}
