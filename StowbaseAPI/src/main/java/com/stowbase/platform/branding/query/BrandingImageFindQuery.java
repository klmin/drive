package com.stowbase.platform.branding.query;

import com.stowbase.platform.branding.enums.BrandingImageType;
import lombok.Builder;
import lombok.Getter;

@Getter
@Builder
public class BrandingImageFindQuery {
    private Integer tenantSeq;
    private BrandingImageType type;
}
