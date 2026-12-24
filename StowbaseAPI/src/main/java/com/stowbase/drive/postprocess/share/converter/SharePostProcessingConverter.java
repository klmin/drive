package com.stowbase.drive.postprocess.share.converter;

import com.stowbase.drive.postprocess.share.service.dto.DeletedUnshareNotifyDto;
import com.stowbase.drive.postprocess.share.service.dto.ShareNotifyDto;
import com.stowbase.drive.postprocess.share.service.dto.ShareTargetChangeNotifyDto;
import com.stowbase.drive.postprocess.share.service.dto.UnshareLookupNotifyDto;
import com.stowbase.drive.postprocess.share.service.dto.UnshareNotifyDto;
import com.stowbase.notification.dto.NotificationWithEventSaveDto;
import com.stowbase.notification.event.enums.ActionType;
import java.util.List;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(
        componentModel = "spring",
        imports = {ActionType.class})
public interface SharePostProcessingConverter {

    @Mapping(target = "actionType", expression = "java(ActionType.SHARED)")
    @Mapping(target = "sharedByUserSeq", source = "dto.userSeq")
    NotificationWithEventSaveDto toNotificationWithEventSaveDto(ShareNotifyDto dto);

    @Mapping(target = "actionType", expression = "java(ActionType.UNSHARED)")
    @Mapping(target = "sharedByUserSeq", source = "dto.userSeq")
    NotificationWithEventSaveDto toNotificationWithEventSaveDto(UnshareNotifyDto dto);

    @Mapping(target = "actionType", expression = "java(ActionType.UNSHARED)")
    @Mapping(target = "sharedByUserSeq", source = "dto.userSeq")
    NotificationWithEventSaveDto toNotificationWithEventSaveDto(
            UnshareLookupNotifyDto dto, List<Integer> targetUserSeqList);

    @Mapping(target = "actionType", expression = "java(ActionType.UNSHARED)")
    @Mapping(target = "sharedByUserSeq", source = "dto.userSeq")
    @Mapping(target = "resourceSeq", source = "resourceSeq")
    @Mapping(target = "fileName", source = "fileName")
    NotificationWithEventSaveDto toNotificationWithEventSaveDto(
            UnshareLookupNotifyDto dto, List<Integer> targetUserSeqList, Long resourceSeq, String fileName);

    @Mapping(target = "actionType", expression = "java(ActionType.UNSHARED)")
    @Mapping(target = "sharedByUserSeq", source = "dto.userSeq")
    NotificationWithEventSaveDto toNotificationWithEventSaveDto(
            DeletedUnshareNotifyDto dto, long resourceSeq, String fileName, List<Integer> targetUserSeqList);

    @Mapping(target = "targetUserSeqList", source = "addedTargetUserSeqList")
    ShareNotifyDto toShareNotifyDto(ShareTargetChangeNotifyDto dto);

    @Mapping(target = "targetUserSeqList", source = "deletedTargetUserSeqList")
    UnshareNotifyDto toUnshareNotifyDto(ShareTargetChangeNotifyDto dto);
}
