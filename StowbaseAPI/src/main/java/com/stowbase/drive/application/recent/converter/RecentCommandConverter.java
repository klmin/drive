package com.stowbase.drive.application.recent.converter;

import com.stowbase.common.page.query.CursorPaginationQuery;
import com.stowbase.common.time.StowbaseTime;
import com.stowbase.drive.application.recent.command.RecentListCommand;
import com.stowbase.drive.application.recent.command.RecentSaveCommand;
import com.stowbase.drive.recent.dto.RecentSaveDto;
import com.stowbase.drive.recent.query.RecentListQuery;
import java.time.Instant;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(
        componentModel = "spring",
        imports = {StowbaseTime.class, Instant.class, CursorPaginationQuery.class})
public interface RecentCommandConverter {

    @Mapping(
            target = "page",
            expression =
                    "java(CursorPaginationQuery.of(command.cursorValue(), command.cursorId(), command.cursorType(), command.pageSize()))")
    @Mapping(target = "userId", source = "command.ownerId")
    @Mapping(target = "isDelete", constant = "false")
    @Mapping(target = "from", expression = "java(StowbaseTime.startOfDay(command.startDate()))")
    @Mapping(target = "to", expression = "java(StowbaseTime.endExclusive(command.endDate()))")
    RecentListQuery toListQuery(RecentListCommand command, int userSeq);

    @Mapping(target = "userSeq", source = "requestUserSeq")
    @Mapping(target = "resourceSeq", source = "command.resourceSeq")
    @Mapping(target = "sharedByUserSeq", source = "userSeq")
    @Mapping(target = "updateDate", expression = "java(Instant.now())")
    RecentSaveDto toSaveDto(RecentSaveCommand command, int userSeq, int requestUserSeq);
}
