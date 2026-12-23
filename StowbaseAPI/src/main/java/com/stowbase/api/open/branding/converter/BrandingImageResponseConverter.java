package com.stowbase.api.open.branding.converter;

import com.stowbase.api.open.branding.response.BrandingImageResponse;
import com.stowbase.branding.result.BrandingImageResult;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring")
public interface BrandingImageResponseConverter {

    @Mapping(target = "data", source = "result.imageData")
    @Mapping(target = "contentLength", expression = "java(result.contentLength())")
    @Mapping(target = "notModified", expression = "java(false)")
    BrandingImageResponse toBrandingImageResponse(BrandingImageResult result, String etag);
}
