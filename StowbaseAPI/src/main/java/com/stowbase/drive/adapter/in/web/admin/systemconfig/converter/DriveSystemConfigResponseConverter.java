package com.stowbase.drive.adapter.in.web.admin.systemconfig.converter;

import com.stowbase.drive.adapter.in.web.admin.systemconfig.response.FileSizeLimitResponse;
import com.stowbase.drive.adapter.in.web.admin.systemconfig.response.StorageResponse;
import com.stowbase.drive.storage.result.StorageDetailResult;
import com.stowbase.platform.systemconfig.data.FileSizeLimitData;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface DriveSystemConfigResponseConverter {
    StorageResponse toStorageResponse(StorageDetailResult result);

    FileSizeLimitResponse toFileSizeLimitResponse(FileSizeLimitData dto);
}
