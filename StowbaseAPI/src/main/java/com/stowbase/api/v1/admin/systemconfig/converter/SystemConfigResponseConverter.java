package com.stowbase.api.v1.admin.systemconfig.converter;

import com.stowbase.api.v1.admin.systemconfig.response.*;
import com.stowbase.storage.result.StorageDetailResult;
import com.stowbase.systemconfig.data.*;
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
