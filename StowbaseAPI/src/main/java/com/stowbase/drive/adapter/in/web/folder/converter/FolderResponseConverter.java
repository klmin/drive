package com.stowbase.drive.adapter.in.web.folder.converter;

import com.stowbase.common.constants.StowbaseConstants;
import com.stowbase.common.file.download.StreamingDownloads;
import com.stowbase.common.response.DownloadLinkResponse;
import com.stowbase.common.response.StreamingDownloadResponse;
import com.stowbase.drive.adapter.in.web.folder.response.FolderUploadResponse;
import com.stowbase.drive.application.folder.info.FolderCreateInfo;
import com.stowbase.drive.application.resource.info.ResourceDownloadLinkInfo;
import com.stowbase.drive.application.resource.info.ResourceZipStreamInfo;
import org.mapstruct.Mapper;

/**
 * application Info → 웹 응답 변환 전담. 다운로드 URL 조립·StreamingResponseBody 복원은 어댑터 몫(ResourceResponseConverter 등가).
 */
@Mapper(componentModel = "spring")
public interface FolderResponseConverter {

    FolderUploadResponse toUploadResponse(FolderCreateInfo info);

    default DownloadLinkResponse toDownloadLinkResponse(ResourceDownloadLinkInfo info) {
        return DownloadLinkResponse.Folder(info.downloadToken());
    }

    default StreamingDownloadResponse toStreamingDownloadResponse(ResourceZipStreamInfo info) {
        return new StreamingDownloadResponse(
                StreamingDownloads.contentDisposition(info.zipFileName()),
                null,
                StowbaseConstants.APPLICATION_ZIP,
                info.writer()::writeTo);
    }
}
