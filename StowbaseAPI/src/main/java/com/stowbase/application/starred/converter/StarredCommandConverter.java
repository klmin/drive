package com.stowbase.application.starred.converter;

import com.stowbase.application.starred.command.StarredListCommand;
import com.stowbase.application.starred.command.StarredSaveCommand;
import com.stowbase.common.page.query.CursorPaginationQuery;
import com.stowbase.common.time.StowbaseTime;
import com.stowbase.starred.dto.StarredSaveDto;
import com.stowbase.starred.query.StarredListQuery;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(
        componentModel = "spring",
        imports = {StowbaseTime.class, CursorPaginationQuery.class})
public interface StarredCommandConverter {

    @Mapping(
            target = "page",
            expression =
                    "java(CursorPaginationQuery.of(command.cursorValue(), command.cursorId(), command.cursorType(), command.pageSize()))")
    @Mapping(target = "userId", source = "command.ownerId")
    @Mapping(target = "isDelete", constant = "false")
    @Mapping(target = "from", expression = "java(StowbaseTime.startOfDay(command.startDate()))")
    @Mapping(target = "to", expression = "java(StowbaseTime.endExclusive(command.endDate()))")
    StarredListQuery toListQuery(StarredListCommand command, int userSeq);

    @Mapping(target = "userSeq", source = "requestUserSeq")
    @Mapping(target = "resourceSeq", source = "command.resourceSeq")
    @Mapping(target = "sharedByUserSeq", source = "userSeq")
    StarredSaveDto toSaveDto(StarredSaveCommand command, int userSeq, int requestUserSeq);
}
