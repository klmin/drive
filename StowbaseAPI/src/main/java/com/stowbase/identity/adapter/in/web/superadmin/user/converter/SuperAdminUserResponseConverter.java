package com.stowbase.identity.adapter.in.web.superadmin.user.converter;

import com.stowbase.identity.adapter.in.web.superadmin.user.response.SuperAdminUserSearchResponse;
import com.stowbase.identity.user.data.UserSearchData;
import java.util.List;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface SuperAdminUserResponseConverter {

    List<SuperAdminUserSearchResponse> toSearchResponse(List<UserSearchData> data);
}
