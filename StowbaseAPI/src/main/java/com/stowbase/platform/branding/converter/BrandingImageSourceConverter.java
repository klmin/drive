package com.stowbase.platform.branding.converter;

import com.stowbase.platform.branding.enums.BrandingImageSource;
import org.springframework.core.convert.converter.Converter;
import org.springframework.stereotype.Component;

@Component
public class BrandingImageSourceConverter implements Converter<String, BrandingImageSource> {
    @Override
    public BrandingImageSource convert(String source) {
        return BrandingImageSource.from(source);
    }
}
