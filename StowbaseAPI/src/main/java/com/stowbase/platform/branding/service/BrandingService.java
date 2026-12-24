package com.stowbase.platform.branding.service;

import com.stowbase.platform.branding.dto.BrandingUpsertDto;

public interface BrandingService {

    void upsert(BrandingUpsertDto dto);
    /** 테넌트 삭제 — 이 테넌트의 행 전부 */
    void deleteByTenant(Integer tenantSeq);
}
