package com.stowbase.drive.adapter.in.web.resource.version.converter;

import com.stowbase.common.file.download.StreamingDownloads;
import com.stowbase.common.response.DownloadLinkResponse;
import com.stowbase.drive.adapter.in.web.resource.version.response.ResourceVersionListResponse;
import com.stowbase.drive.application.file.info.FileStreamInfo;
import com.stowbase.drive.application.resource.info.ResourceDownloadLinkInfo;
import com.stowbase.drive.application.version.info.VersionListInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.List;
import org.mapstruct.Mapper;
import org.springframework.http.ResponseEntity;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

/**
 * application Info → 웹 응답 변환 전담. 다운로드 URL 조립·StreamingResponseBody 복원은 어댑터 몫(FileResponseConverter 등가).
 */
@Mapper(componentModel = "spring")
public interface ResourceVersionResponseConverter {

    List<ResourceVersionListResponse> toListResponses(List<VersionListInfo> infos);

    default DownloadLinkResponse toDownloadLinkResponse(Long resourceSeq, ResourceDownloadLinkInfo info) {
        return DownloadLinkResponse.Version(resourceSeq, info.downloadToken());
    }

    /** 이어받기(Range)까지 지원하는 응답 — 다운로드 링크(토큰)용 */
    default ResponseEntity<StreamingResponseBody> toResumableResponse(
            FileStreamInfo info, HttpServletRequest request, HttpServletResponse response) {
        return StreamingDownloads.resumable(info.fileName(), info.opener(), request, response);
    }
}
