package com.stowbase.api.v1.admin.systemconfig.converter;

import com.stowbase.api.v1.admin.systemconfig.response.AccessRestrictionResponse;
import com.stowbase.api.v1.admin.systemconfig.response.FileSizeLimitResponse;
import com.stowbase.api.v1.admin.systemconfig.response.IntellectResponse;
import com.stowbase.api.v1.admin.systemconfig.response.MfaStatusResponse;
import com.stowbase.api.v1.admin.systemconfig.response.OfficeResponse;
import com.stowbase.api.v1.admin.systemconfig.response.StorageResponse;
import com.stowbase.storage.result.StorageDetailResult;
import com.stowbase.systemconfig.data.AccessRestrictionData;
import com.stowbase.systemconfig.data.FileSizeLimitData;
import com.stowbase.systemconfig.data.IntellectData;
import com.stowbase.systemconfig.data.MfaStatusData;
import com.stowbase.systemconfig.data.OfficeData;
import java.util.List;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface SystemConfigResponseConverter {
    OfficeResponse toOfficeResponse(OfficeData dto);

    StorageResponse toStorageResponse(StorageDetailResult result);

    IntellectResponse toIntellectResponse(IntellectData dto);

    FileSizeLimitResponse toFileSizeLimitResponse(FileSizeLimitData dto);

    MfaStatusResponse toMfaStatusResponse(MfaStatusData dto);

    AccessRestrictionResponse toAccessRestrictionStatusResponse(
            AccessRestrictionData dto, List<String> allowedCountries, List<String> allowedIps);
}
