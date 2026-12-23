package com.stowbase.cleanup.user.converter;

import com.stowbase.cleanup.user.service.dto.UserCleanUpDto;
import com.stowbase.user.query.UserDeleteMarkQuery;
import com.stowbase.user.query.UserPendingDeleteTargetQuery;
import java.time.Instant;
import java.util.List;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(
        componentModel = "spring",
        imports = {Instant.class})
public interface UserCleanUpConverter {

    UserPendingDeleteTargetQuery toUserPendingDeleteTargetQuery(UserCleanUpDto dto);

    @Mapping(target = "deleteDate", expression = "java(Instant.now())")
    UserDeleteMarkQuery toUserDeleteMarkQuery(
            List<Integer> userSeqList, Integer updateUserSeq, boolean requirePendingDelete);
}
