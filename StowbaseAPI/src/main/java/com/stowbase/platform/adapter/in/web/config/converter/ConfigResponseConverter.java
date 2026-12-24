package com.stowbase.platform.adapter.in.web.config.converter;

import com.stowbase.platform.adapter.in.web.config.response.FileSizeLimitResponse;
import com.stowbase.platform.adapter.in.web.config.response.OfficeResponse;
import com.stowbase.platform.systemconfig.data.FileSizeLimitData;
import com.stowbase.platform.systemconfig.data.OfficeData;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface ConfigResponseConverter {
    FileSizeLimitResponse toFileSizeLimitResponse(FileSizeLimitData dto);

    OfficeResponse toOfficeResponse(OfficeData dto);
}
