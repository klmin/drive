package com.stowbase.platform.branding.converter;

import com.stowbase.platform.branding.dto.BrandingUpsertDto;
import com.stowbase.platform.branding.entity.Branding;
import com.stowbase.platform.branding.enums.BrandingImageType;
import com.stowbase.platform.branding.query.BrandingImageFindQuery;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring")
public interface BrandingConverter {

    @Mapping(target = "type", source = "brandingImageType")
    BrandingImageFindQuery toBrandingImageFindQuery(Integer tenantSeq, BrandingImageType brandingImageType);

    Branding toBrandingUpsert(BrandingUpsertDto dto);
}
