package com.stowbase.platform.adapter.in.web.config.converter;

import com.stowbase.platform.adapter.in.web.config.response.ClientConfigResponse;
import com.stowbase.platform.adapter.in.web.config.response.FileSizeLimitResponse;
import com.stowbase.platform.adapter.in.web.config.response.OfficeResponse;
import com.stowbase.platform.systemconfig.data.ClientConfigData;
import com.stowbase.platform.systemconfig.data.FileSizeLimitData;
import com.stowbase.platform.systemconfig.data.OfficeData;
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
