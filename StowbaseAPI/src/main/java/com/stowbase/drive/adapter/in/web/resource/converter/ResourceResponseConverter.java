package com.stowbase.drive.adapter.in.web.resource.converter;

import com.stowbase.common.constants.StowbaseConstants;
import com.stowbase.common.file.download.StreamingDownloads;
import com.stowbase.common.page.CursorApiPage;
import com.stowbase.common.page.info.CursorPageInfo;
import com.stowbase.common.response.DownloadLinkResponse;
import com.stowbase.common.response.StreamingDownloadResponse;
import com.stowbase.drive.adapter.in.web.resource.response.ResourceDetailResponse;
import com.stowbase.drive.adapter.in.web.resource.response.ResourceExistsResponse;
import com.stowbase.drive.adapter.in.web.resource.response.ResourceListResponse;
import com.stowbase.drive.adapter.in.web.resource.response.ResourceShareLinkResponse;
import com.stowbase.drive.adapter.in.web.resource.response.ResourceTreeResponse;
import com.stowbase.drive.application.resource.info.ResourceDetailInfo;
import com.stowbase.drive.application.resource.info.ResourceDownloadLinkInfo;
import com.stowbase.drive.application.resource.info.ResourceExistsInfo;
import com.stowbase.drive.application.resource.info.ResourceListInfo;
import com.stowbase.drive.application.resource.info.ResourceShareLinkInfo;
import com.stowbase.drive.application.resource.info.ResourceTreeInfo;
import com.stowbase.drive.application.resource.info.ResourceZipStreamInfo;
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
                StreamingDownloads.contentDisposition(info.zipFileName()),
                null,
                StowbaseConstants.APPLICATION_ZIP,
                info.writer()::writeTo);
    }

    default DownloadLinkResponse toDownloadLinkResponse(ResourceDownloadLinkInfo info) {
        return DownloadLinkResponse.Multi(info.downloadToken());
    }
}
