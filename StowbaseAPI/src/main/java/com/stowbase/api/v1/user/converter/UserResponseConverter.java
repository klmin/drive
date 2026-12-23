package com.stowbase.api.v1.user.converter;

import com.stowbase.api.v1.user.response.UserSearchResponse;
import com.stowbase.user.data.UserData;
import java.util.List;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface UserResponseConverter {
    List<UserSearchResponse> toUserSearchResponseList(List<UserData> userData);
}
