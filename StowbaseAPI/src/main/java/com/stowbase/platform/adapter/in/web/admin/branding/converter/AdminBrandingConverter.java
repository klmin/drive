package com.stowbase.platform.adapter.in.web.admin.branding.converter;

import com.stowbase.common.exception.ApiRuntimeException;
import com.stowbase.platform.adapter.in.web.admin.branding.request.BrandingUpsertRequest;
import com.stowbase.platform.adapter.in.web.admin.branding.response.BrandingSettingResponse;
import com.stowbase.platform.branding.data.BrandingMetaData;
import com.stowbase.platform.branding.dto.BrandingUpsertDto;
import com.stowbase.platform.branding.exception.BrandingErrorCode;
import java.io.IOException;
import org.mapstruct.Mapper;
import org.springframework.web.multipart.MultipartFile;

@Mapper(componentModel = "spring")
public interface AdminBrandingConverter {

    BrandingSettingResponse toResponse(BrandingMetaData data);

    default BrandingUpsertDto toUpsertDto(Integer tenantSeq, BrandingUpsertRequest request) {
        var favicon = toImageData(request, request.favicon());
        var logoIcon = toImageData(request, request.logoIcon());
        var logoImage = toImageData(request, request.logoImage());
        var emailLogo = toImageData(request, request.emailLogo());

        return BrandingUpsertDto.builder()
                .tenantSeq(tenantSeq)
                .tabTitle(request.tabTitle())
                .serviceName(request.serviceName())
                .useDefault(request.useDefault())
                .faviconData(favicon.data())
                .faviconContentType(favicon.contentType())
                .logoIconData(logoIcon.data())
                .logoIconContentType(logoIcon.contentType())
                .logoImageData(logoImage.data())
                .logoImageContentType(logoImage.contentType())
                .emailLogoData(emailLogo.data())
                .emailLogoContentType(emailLogo.contentType())
                .build();
    }

    record ImageData(byte[] data, String contentType) {}

    default ImageData toImageData(BrandingUpsertRequest request, MultipartFile file) {
        try {
            // 기본 브랜딩이면 이미지를 저장하지 않는다 — 크기 검사도 건너뛰므로 읽지 않는다
            boolean hasFile = !Boolean.TRUE.equals(request.useDefault()) && file != null && !file.isEmpty();
            return new ImageData(hasFile ? file.getBytes() : null, hasFile ? file.getContentType() : null);
        } catch (IOException e) {
            throw new ApiRuntimeException(BrandingErrorCode.IMAGE_CONVERT_FAILED);
        }
    }
}
