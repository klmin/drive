package com.stowbase.api.v1.superadmin.tenant.converter;

import com.stowbase.api.v1.superadmin.tenant.response.SuperAdminTenantDetailResponse;
import com.stowbase.api.v1.superadmin.tenant.response.SuperAdminTenantListResponse;
import com.stowbase.constants.StowbaseConstants;
import com.stowbase.license.result.LicenseSummary;
import com.stowbase.tenant.data.TenantData;
import org.mapstruct.Context;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

import java.util.List;

@Mapper(componentModel = "spring", imports = {StowbaseConstants.class})
public interface SuperAdminTenantResponseConverter {

    @Mapping(target = "license", expression = "java(toLicenseInfo(summary))")
    @Mapping(target = "office", source = "office")
    SuperAdminTenantListResponse toListResponse(TenantData tenant, String clientUrl,
                                                SuperAdminTenantListResponse.OfficeInfo office, @Context LicenseSummary summary);

    SuperAdminTenantDetailResponse toDetailResponse(TenantData tenant, List<String> allowedIps, Long totalQuotaByte);

    default SuperAdminTenantListResponse.LicenseInfo toLicenseInfo(LicenseSummary summary) {
        if (summary == null) {
            return null;
        }
        SuperAdminTenantListResponse.SeatInfo seatInfo = null;
        if (summary.seat() != null) {
            seatInfo = new SuperAdminTenantListResponse.SeatInfo(
                    summary.seat().current(),
                    summary.seat().max()
            );
        }
        return new SuperAdminTenantListResponse.LicenseInfo(
                summary.state(),
                summary.expiresOn(),
                seatInfo
        );
    }
}
