package com.stowbase.platform.adapter.in.web.admin.branding.converter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

import com.stowbase.platform.adapter.in.web.admin.branding.request.BrandingUpsertRequest;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;
import org.springframework.web.multipart.MultipartFile;

class AdminBrandingConverterTest {

    @Test
    void 기본_브랜딩이면_함께_온_파일을_읽지_않는다() {
        var file = mock(MultipartFile.class);

        var dto = Mappers.getMapper(AdminBrandingConverter.class)
                .toUpsertDto(1, new BrandingUpsertRequest("탭", "이름", true, file, file, file, file));

        verifyNoInteractions(file);
        assertThat(dto).hasFieldOrPropertyWithValue("logoImageData", null);
    }
}
