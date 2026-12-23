package com.stowbase.branding.service;

import com.stowbase.branding.converter.BrandingConverter;
import com.stowbase.branding.data.BrandingImageData;
import com.stowbase.branding.data.BrandingMetaData;
import com.stowbase.branding.enums.BrandingImageType;
import com.stowbase.branding.exception.BrandingErrorCode;
import com.stowbase.branding.repository.BrandingQueryRepository;
import com.stowbase.common.valid.StowbaseAssert;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class DefaultBrandingFindService implements BrandingFindService {

    private final BrandingConverter brandingConverter;
    private final BrandingQueryRepository brandingQueryRepository;

    @Override
    public BrandingMetaData findMetaOrThrow(int tenantSeq) {
        var meta = findMeta(tenantSeq);
        StowbaseAssert.throwIfNull(meta, BrandingErrorCode.BRANDING_NOT_FOUND);
        return meta;
    }

    @Override
    public BrandingMetaData findMeta(int tenantSeq) {
        return brandingQueryRepository.findMeta(tenantSeq);
    }

    @Override
    public BrandingImageData findBrandingImage(int tenantSeq, BrandingImageType brandingImageType) {
        var query = brandingConverter.toBrandingImageFindQuery(tenantSeq, brandingImageType);
        BrandingImageData data = brandingQueryRepository.findBrandingImage(query);
        StowbaseAssert.throwIfNull(data, BrandingErrorCode.BRANDING_NOT_FOUND);
        return data;
    }
}
