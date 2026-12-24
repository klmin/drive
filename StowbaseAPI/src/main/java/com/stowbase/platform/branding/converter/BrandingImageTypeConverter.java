package com.stowbase.platform.branding.converter;

import com.stowbase.platform.branding.enums.BrandingImageType;
import org.springframework.core.convert.converter.Converter;
import org.springframework.stereotype.Component;

@Component
public class BrandingImageTypeConverter implements Converter<String, BrandingImageType> {
    @Override
    public BrandingImageType convert(String source) {
        return BrandingImageType.fromPath(source);
    }
}
