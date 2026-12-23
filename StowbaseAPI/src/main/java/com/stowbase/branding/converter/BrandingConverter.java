package com.stowbase.branding.converter;

import com.stowbase.branding.dto.BrandingUpsertDto;
import com.stowbase.branding.entity.Branding;
import com.stowbase.branding.enums.BrandingImageType;
import com.stowbase.branding.query.BrandingImageFindQuery;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring")
public interface BrandingConverter {
    
    @Mapping(target = "type", source = "brandingImageType")
    BrandingImageFindQuery toBrandingImageFindQuery(Integer tenantSeq, BrandingImageType brandingImageType);
    
    Branding toBrandingUpsert(BrandingUpsertDto dto);
}
