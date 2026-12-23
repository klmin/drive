package com.stowbase.share.converter;

import com.stowbase.permission.model.Permissions;
import com.stowbase.permission.support.PermissionHolder;
import com.stowbase.share.data.ShareUserData;
import com.stowbase.share.dto.ShareSaveDto;
import com.stowbase.share.entity.Share;
import com.stowbase.share.query.ShareDeleteQuery;
import com.stowbase.share.query.ShareDeleteResourceQuery;
import com.stowbase.share.query.ShareDeleteResourcesQuery;
import com.stowbase.share.query.ShareUsersFindQuery;
import com.stowbase.share.query.ShareWithTargetsFindQuery;
import com.stowbase.share.query.SharedResourceFindQuery;
import com.stowbase.share.query.SharedResourceNearestFindQuery;
import com.stowbase.share.query.UnsharedResourcesFindQuery;
import com.stowbase.share.target.data.ShareTargetUserData;
import java.util.Collection;
import java.util.List;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring")
public interface ShareConverter {

    ShareDeleteResourceQuery toShareDeleteResourceQuery(Long resourceSeq, int userSeq);

    ShareDeleteResourcesQuery toShareDeleteResourcesQuery(Collection<Long> resourceSeqList, int userSeq);

    @Mapping(target = "canView", defaultValue = "true")
    @Mapping(target = "canEdit", defaultValue = "false")
    @Mapping(target = "canDownload", defaultValue = "false")
    @Mapping(target = "canUpload", defaultValue = "false")
    @Mapping(target = "canDelete", defaultValue = "false")
    @Mapping(target = "canShare", defaultValue = "false")
    @Mapping(target = "isPasswordEnabled", defaultValue = "false")
    Share toSaveShare(ShareSaveDto dto);

    SharedResourceFindQuery toSharedResourceFindQuery(Long shareSeq, Long resourceSeq, int userSeq, boolean isDelete);

    Permissions toPermissions(PermissionHolder permissionHolder);

    ShareWithTargetsFindQuery toShareWithTargetsFindQuery(Long shareSeq, int userSeq, boolean isDelete);

    ShareDeleteQuery toShareDeleteQuery(Long shareSeq, int userSeq);

    ShareUsersFindQuery toShareUsersFindQuery(Long shareSeq, int userSeq, boolean isDelete);

    SharedResourceNearestFindQuery toShareNearestAncestorFindQuery(
            Long resourceSeq, Long shareSeq, int userSeq, boolean isDelete);

    SharedResourceNearestFindQuery toShareNearestDescendantFindQuery(
            Long resourceSeq, Long shareSeq, Long rootResourceSeq, int userSeq, boolean isDelete);

    UnsharedResourcesFindQuery toUnSharedResourcesFindQuery(Long shareSeq, int userSeq, boolean isDelete);

    List<ShareUserData> toShareUsersData(List<ShareTargetUserData> shareTargetUsers);
}
