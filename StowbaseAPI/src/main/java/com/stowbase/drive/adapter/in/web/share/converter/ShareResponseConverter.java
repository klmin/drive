package com.stowbase.drive.adapter.in.web.share.converter;

import com.stowbase.drive.adapter.in.web.share.response.ShareDetailResponse;
import com.stowbase.drive.adapter.in.web.share.response.ShareLinkAccessResponse;
import com.stowbase.drive.adapter.in.web.share.response.ShareSaveResponse;
import com.stowbase.drive.adapter.in.web.share.response.ShareTypesResponse;
import com.stowbase.drive.adapter.in.web.share.response.ShareUserListResponse;
import com.stowbase.drive.adapter.in.web.share.response.ShareUserSearchResponse;
import com.stowbase.drive.application.share.info.ShareDetailInfo;
import com.stowbase.drive.application.share.info.ShareLinkAccessInfo;
import com.stowbase.drive.application.share.info.ShareSaveInfo;
import com.stowbase.drive.application.share.info.ShareTypesInfo;
import com.stowbase.drive.application.share.info.ShareUserInfo;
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
