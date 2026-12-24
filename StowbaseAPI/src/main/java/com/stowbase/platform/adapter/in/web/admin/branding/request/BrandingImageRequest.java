package com.stowbase.platform.adapter.in.web.admin.branding.request;

import com.stowbase.platform.branding.enums.BrandingImageSource;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import org.springframework.web.bind.annotation.RequestParam;

public record BrandingImageRequest(
        @Schema(
                title = "Branding image source",
                description = "CUSTOM returns the uploaded branding image; DEFAULT returns the built-in image.")
        @NotNull
        @RequestParam
        BrandingImageSource source) {}
