package com.stowbase.identity.adapter.in.web.admin.systemconfig.converter;

import com.stowbase.identity.adapter.in.web.admin.systemconfig.response.AccessRestrictionResponse;
import com.stowbase.identity.adapter.in.web.admin.systemconfig.response.IntellectResponse;
import com.stowbase.identity.adapter.in.web.admin.systemconfig.response.MfaStatusResponse;
import com.stowbase.identity.adapter.in.web.admin.systemconfig.response.OfficeResponse;
import com.stowbase.platform.systemconfig.data.AccessRestrictionData;
import com.stowbase.platform.systemconfig.data.IntellectData;
import com.stowbase.platform.systemconfig.data.MfaStatusData;
import com.stowbase.platform.systemconfig.data.OfficeData;
import java.util.List;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface SystemConfigResponseConverter {
    OfficeResponse toOfficeResponse(OfficeData dto);

    IntellectResponse toIntellectResponse(IntellectData dto);

    MfaStatusResponse toMfaStatusResponse(MfaStatusData dto);

    AccessRestrictionResponse toAccessRestrictionStatusResponse(
            AccessRestrictionData dto, List<String> allowedCountries, List<String> allowedIps);
}
