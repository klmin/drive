package com.stowbase.api.v1.config.converter;

import com.stowbase.api.v1.config.response.ClientConfigResponse;
import com.stowbase.api.v1.config.response.FileSizeLimitResponse;
import com.stowbase.api.v1.config.response.OfficeResponse;
import com.stowbase.systemconfig.data.ClientConfigData;
import com.stowbase.systemconfig.data.FileSizeLimitData;
import com.stowbase.systemconfig.data.OfficeData;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring")
public interface ConfigResponseConverter {
    FileSizeLimitResponse toFileSizeLimitResponse(FileSizeLimitData dto);

    OfficeResponse toOfficeResponse(OfficeData dto);

    @Mapping(source = "tenantCount", target = "tenantCount")
    ClientConfigResponse toClientConfigResponse(
            ClientConfigData dto, int tenantCount, boolean documentAiStatus, boolean assistantSearchStatus);
}
