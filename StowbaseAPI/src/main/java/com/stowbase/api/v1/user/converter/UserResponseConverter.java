package com.stowbase.api.v1.user.converter;

import com.stowbase.api.v1.user.response.UserSearchResponse;
import com.stowbase.user.data.UserData;
import org.mapstruct.Mapper;

import java.util.List;

@Mapper(componentModel = "spring")
public interface UserResponseConverter {
    List<UserSearchResponse> toUserSearchResponseList(List<UserData> userData);
}
