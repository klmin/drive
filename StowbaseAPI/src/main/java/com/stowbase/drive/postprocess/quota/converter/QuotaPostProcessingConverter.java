package com.stowbase.drive.postprocess.quota.converter;

import com.stowbase.drive.postprocess.quota.dto.QuotaStateChangeNotifyDto;
import com.stowbase.notification.dto.NotificationWithEventSaveDto;
import com.stowbase.notification.event.enums.ActionType;
import java.time.Instant;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(
        componentModel = "spring",
        imports = {ActionType.class})
public interface QuotaPostProcessingConverter {
    QuotaStateChangeNotifyDto toQuotaStateChangeNotifyDto(Integer userSeq, int actorUserSeq, Instant occurredDatetime);

    @Mapping(target = "actionType", expression = "java(ActionType.STORAGE_WARNING)")
    @Mapping(target = "sharedByUserSeq", source = "dto.userSeq")
    NotificationWithEventSaveDto toNotificationWithEventSaveDto(QuotaStateChangeNotifyDto dto, int usagePercentage);
}
