package com.stowbase.drive.application.share.converter;

import com.stowbase.common.page.query.CursorPaginationQuery;
import com.stowbase.common.time.StowbaseTime;
import com.stowbase.drive.application.share.command.SharedListCommand;
import com.stowbase.drive.share.target.query.ShareTargetListQuery;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(
        componentModel = "spring",
        imports = {StowbaseTime.class, CursorPaginationQuery.class})
public interface SharedCommandConverter {

    @Mapping(
            target = "page",
            expression =
                    "java(CursorPaginationQuery.of(command.cursorValue(), command.cursorId(), command.cursorType(), command.pageSize()))")
    @Mapping(target = "userId", source = "command.ownerId")
    @Mapping(target = "isDelete", constant = "false")
    @Mapping(target = "from", expression = "java(StowbaseTime.startOfDay(command.startDate()))")
    @Mapping(target = "to", expression = "java(StowbaseTime.endExclusive(command.endDate()))")
    ShareTargetListQuery toListQuery(SharedListCommand command, int userSeq);
}
