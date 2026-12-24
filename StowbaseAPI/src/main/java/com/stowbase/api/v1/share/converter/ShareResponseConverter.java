package com.stowbase.api.v1.share.converter;

import com.stowbase.api.v1.share.response.ShareDetailResponse;
import com.stowbase.api.v1.share.response.ShareLinkAccessResponse;
import com.stowbase.api.v1.share.response.ShareSaveResponse;
import com.stowbase.api.v1.share.response.ShareTypesResponse;
import com.stowbase.api.v1.share.response.ShareUserListResponse;
import com.stowbase.api.v1.share.response.ShareUserSearchResponse;
import com.stowbase.application.share.info.ShareDetailInfo;
import com.stowbase.application.share.info.ShareLinkAccessInfo;
import com.stowbase.application.share.info.ShareSaveInfo;
import com.stowbase.application.share.info.ShareTypesInfo;
import com.stowbase.application.share.info.ShareUserInfo;
import java.util.List;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface ShareResponseConverter {

    ShareSaveResponse toShareSaveResponse(ShareSaveInfo info);

    ShareDetailResponse toShareDetailResponse(ShareDetailInfo info);

    List<ShareUserListResponse> toShareUsersResponse(List<ShareUserInfo> infos);

    ShareUserSearchResponse.UserSearchItem toUserSearchItem(ShareUserInfo info);

    default ShareUserSearchResponse toShareUserSearchResponse(List<ShareUserInfo> infos) {
        return new ShareUserSearchResponse(
                infos.stream().map(this::toUserSearchItem).toList());
    }

    ShareLinkAccessResponse toShareLinkAccessResponse(ShareLinkAccessInfo info);

    ShareTypesResponse toShareTypesResponse(ShareTypesInfo info);
}
