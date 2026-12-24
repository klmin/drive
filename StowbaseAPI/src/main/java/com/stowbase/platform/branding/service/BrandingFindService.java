package com.stowbase.platform.branding.service;

import com.stowbase.platform.branding.data.BrandingImageData;
import com.stowbase.platform.branding.data.BrandingMetaData;
import com.stowbase.platform.branding.enums.BrandingImageType;

public interface BrandingFindService {
    BrandingMetaData findMetaOrThrow(int tenantSeq);

    BrandingMetaData findMeta(int tenantSeq);

    BrandingImageData findBrandingImage(int tenantSeq, BrandingImageType brandingImageType);
}
