package com.stowbase.branding.query;

import com.stowbase.branding.enums.BrandingImageType;
import lombok.Builder;
import lombok.Getter;

@Getter
@Builder
public class BrandingImageFindQuery {
    private Integer tenantSeq;
    private BrandingImageType type;
}
