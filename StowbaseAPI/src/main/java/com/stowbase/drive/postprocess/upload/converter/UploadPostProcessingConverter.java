package com.stowbase.drive.postprocess.upload.converter;

import com.stowbase.drive.postprocess.upload.dto.SharingUploadNotifyDto;
import com.stowbase.notification.dto.NotificationWithEventSaveDto;
import com.stowbase.notification.event.enums.ActionType;
import java.util.Collection;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(
        componentModel = "spring",
        imports = {ActionType.class})
public interface UploadPostProcessingConverter {

    @Mapping(target = "actionType", expression = "java(ActionType.FILE_UPLOAD)")
    @Mapping(target = "sharedByUserSeq", source = "dto.userSeq")
    NotificationWithEventSaveDto toNotificationWithEventSaveDto(
            SharingUploadNotifyDto dto, Collection<Integer> targetUserSeqList);
}
