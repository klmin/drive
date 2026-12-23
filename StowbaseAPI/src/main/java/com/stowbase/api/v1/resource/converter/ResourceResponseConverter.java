package com.stowbase.api.v1.resource.converter;

import com.stowbase.api.page.CursorApiPage;
import com.stowbase.api.response.DownloadLinkResponse;
import com.stowbase.api.response.StreamingDownloadResponse;
import com.stowbase.api.v1.resource.response.ResourceDetailResponse;
import com.stowbase.api.v1.resource.response.ResourceExistsResponse;
import com.stowbase.api.v1.resource.response.ResourceListResponse;
import com.stowbase.api.v1.resource.response.ResourceShareLinkResponse;
import com.stowbase.api.v1.resource.response.ResourceTreeResponse;
import com.stowbase.application.page.CursorPageInfo;
import com.stowbase.application.resource.info.ResourceDetailInfo;
import com.stowbase.application.resource.info.ResourceDownloadLinkInfo;
import com.stowbase.application.resource.info.ResourceExistsInfo;
import com.stowbase.application.resource.info.ResourceListInfo;
import com.stowbase.application.resource.info.ResourceShareLinkInfo;
import com.stowbase.application.resource.info.ResourceTreeInfo;
import com.stowbase.application.resource.info.ResourceZipStreamInfo;
import com.stowbase.constants.StowbaseConstants;
import com.stowbase.util.ResourceUtil;
import java.util.List;
import org.mapstruct.Mapper;

/**
 * application Info → 웹 응답 변환 전담. 도메인 result → Info 조립은 ResourceInfoConverter가 담당한다.
 */
@Mapper(componentModel = "spring")
public interface ResourceResponseConverter {

    ResourceExistsResponse toExistsResponse(ResourceExistsInfo info);

    ResourceListResponse toListResponse(ResourceListInfo info);

    List<ResourceListResponse> toListResponse(List<ResourceListInfo> infos);

    ResourceDetailResponse toDetailResponse(ResourceDetailInfo info);

    List<ResourceTreeResponse> toResourceTreeResponse(List<ResourceTreeInfo> infos);

    ResourceShareLinkResponse toShareLinkResponse(ResourceShareLinkInfo info);

    default CursorApiPage<?> toCursorApiPage(CursorPageInfo<?> info) {
        return CursorApiPage.of(
                info.pageSize(), info.nextCursorValue(), info.nextCursor(), info.nextCursorType(), info.hasNext());
    }

    default StreamingDownloadResponse toStreamingDownloadResponse(ResourceZipStreamInfo info) {
        return new StreamingDownloadResponse(
                ResourceUtil.createContentDisposition(info.zipFileName()),
                null,
                StowbaseConstants.APPLICATION_ZIP,
                info.writer()::writeTo);
    }

    default DownloadLinkResponse toDownloadLinkResponse(ResourceDownloadLinkInfo info) {
        return DownloadLinkResponse.Multi(info.downloadToken());
    }
}
