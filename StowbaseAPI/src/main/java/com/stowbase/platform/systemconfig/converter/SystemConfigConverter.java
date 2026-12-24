package com.stowbase.platform.systemconfig.converter;

import com.stowbase.common.constants.StowbaseConstants;
import com.stowbase.platform.adapter.in.web.admin.systemconfig.request.AccessRestrictionUpdateRequest;
import com.stowbase.platform.adapter.in.web.admin.systemconfig.request.FileSizeLimitUpdateRequest;
import com.stowbase.platform.adapter.in.web.admin.systemconfig.request.IntellectUpdateRequest;
import com.stowbase.platform.adapter.in.web.admin.systemconfig.request.MfaStatusUpdateRequest;
import com.stowbase.platform.systemconfig.entity.SystemConfig;
import com.stowbase.platform.systemconfig.enums.SystemConfigKey;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public class SystemConfigConverter {

    public SystemConfig toUpsertFileSizeLimitSystemConfig(
            FileSizeLimitUpdateRequest request, Integer tenantSeq, Integer loginUserSeq) {
        Long maxFileUploadSize = request.maxFileUploadSize();
        String stored = (maxFileUploadSize == null)
                ? String.valueOf(StowbaseConstants.SIZE_LIMIT_UNLIMITED)
                : maxFileUploadSize.toString();
        return SystemConfig.createSystemConfig(
                tenantSeq, SystemConfigKey.MAX_FILE_UPLOAD_SIZE.getDbKey(), stored, loginUserSeq);
    }

    public SystemConfig toUpsertMfaStatusSystemConfig(
            MfaStatusUpdateRequest request, Integer tenantSeq, Integer loginUserSeq) {
        return SystemConfig.createSystemConfig(
                tenantSeq, SystemConfigKey.MFA_STATUS.getDbKey(), String.valueOf(request.enabled()), loginUserSeq);
    }

    public SystemConfig toUpsertAccessRestrictionStatusSystemConfig(
            AccessRestrictionUpdateRequest request, Integer tenantSeq, Integer loginUserSeq) {
        return SystemConfig.createSystemConfig(
                tenantSeq,
                SystemConfigKey.ACCESS_RESTRICTION_STATUS.getDbKey(),
                String.valueOf(request.enabled()),
                loginUserSeq);
    }

    public SystemConfig toUpsertIntellectStatusSystemConfig(
            IntellectUpdateRequest request, Integer tenantSeq, Integer loginUserSeq) {
        return SystemConfig.createSystemConfig(
                tenantSeq,
                SystemConfigKey.INTELLECT_STATUS.getDbKey(),
                String.valueOf(request.enabled()),
                loginUserSeq);
    }
}
