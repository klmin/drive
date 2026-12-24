package com.stowbase.platform.branding.result;

public record BrandingImageResult(byte[] imageData, String contentType) {
    public long contentLength() {
        return imageData.length;
    }
}
