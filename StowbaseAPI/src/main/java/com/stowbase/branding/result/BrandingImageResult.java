package com.stowbase.branding.result;

public record BrandingImageResult
(
    byte[] imageData,
    String contentType
)
{
    public long contentLength() {
        return imageData.length;
    }
}
