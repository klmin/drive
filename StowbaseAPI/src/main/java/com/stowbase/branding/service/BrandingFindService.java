package com.stowbase.branding.service;

import com.stowbase.branding.data.BrandingImageData;
import com.stowbase.branding.data.BrandingMetaData;
import com.stowbase.branding.enums.BrandingImageType;

public interface BrandingFindService {
    BrandingMetaData findMetaOrThrow(int tenantSeq);

    BrandingMetaData findMeta(int tenantSeq);

    BrandingImageData findBrandingImage(int tenantSeq, BrandingImageType brandingImageType);
}
