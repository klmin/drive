package com.stowbase.identity.adapter.in.web.user.converter;

import com.stowbase.identity.adapter.in.web.user.response.UserSearchResponse;
import com.stowbase.identity.user.data.UserData;
import java.util.List;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface UserResponseConverter {
    List<UserSearchResponse> toUserSearchResponseList(List<UserData> userData);
}
