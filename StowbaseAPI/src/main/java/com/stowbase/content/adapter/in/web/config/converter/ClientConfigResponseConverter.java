package com.stowbase.content.adapter.in.web.config.converter;

import com.stowbase.content.adapter.in.web.config.response.ClientConfigResponse;
import com.stowbase.platform.systemconfig.data.ClientConfigData;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface ClientConfigResponseConverter {
    ClientConfigResponse toResponse(
            ClientConfigData dto, int tenantCount, boolean documentAiStatus, boolean assistantSearchStatus);
}
