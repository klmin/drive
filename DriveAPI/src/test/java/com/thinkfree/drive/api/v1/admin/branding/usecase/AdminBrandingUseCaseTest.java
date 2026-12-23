package com.thinkfree.drive.api.v1.admin.branding.usecase;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.thinkfree.drive.api.v1.admin.branding.converter.AdminBrandingConverter;
import com.thinkfree.drive.api.v1.admin.branding.request.BrandingUpsertRequest;
import com.thinkfree.drive.branding.dto.BrandingUpsertDto;
import com.thinkfree.drive.branding.exception.BrandingErrorCode;
import com.thinkfree.drive.branding.service.BrandingFindService;
import com.thinkfree.drive.branding.service.BrandingMetaService;
import com.thinkfree.drive.branding.service.BrandingService;
import com.thinkfree.drive.global.security.TenantContext;
import com.thinkfree.drive.license.service.LicenseService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
@DisplayName("AdminBrandingUseCase — 화이트 라벨 라이선스에 따른 저장")
class AdminBrandingUseCaseTest {

    private static final int TENANT = 7;
    private static final BrandingUpsertRequest REQUEST =
            new BrandingUpsertRequest("우리회사 드라이브", "우리드라이브", true, null, null, null, null);

    @Mock
    private BrandingService brandingService;

    @Mock
    private BrandingFindService brandingFindService;

    @Mock
    private BrandingMetaService brandingMetaService;

    @Mock
    private AdminBrandingConverter converter;

    @Mock
    private LicenseService licenseService;

    @InjectMocks
    private AdminBrandingUseCase useCase;

    @BeforeEach
    void setTenant() {
        TenantContext.set(TENANT);
    }

    @AfterEach
    void clearTenant() {
        TenantContext.clear();
    }

    @Test
    @DisplayName("라이선스가 없으면 저장하지 않고 거부한다")
    void rejectsWithoutLicense() {
        when(licenseService.isPaidWhiteLabel(TENANT)).thenReturn(false);

        assertThatThrownBy(() -> useCase.upsert(REQUEST))
                .hasFieldOrPropertyWithValue("code", BrandingErrorCode.WHITE_LABEL_NOT_LICENSED);
        verifyNoInteractions(brandingService);
    }

    @Test
    @DisplayName("라이선스가 있으면 저장한다")
    void savesWithLicense() {
        var dto = BrandingUpsertDto.builder().tenantSeq(TENANT).build();
        when(licenseService.isPaidWhiteLabel(TENANT)).thenReturn(true);
        when(converter.toUpsertDto(TENANT, REQUEST)).thenReturn(dto);

        useCase.upsert(REQUEST);

        verify(brandingService).upsert(dto);
    }
}
