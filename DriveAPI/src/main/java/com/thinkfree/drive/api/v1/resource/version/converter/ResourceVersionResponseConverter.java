package com.thinkfree.drive.api.v1.resource.version.converter;

import com.thinkfree.drive.api.response.DownloadLinkResponse;
import com.thinkfree.drive.api.response.StreamingDownloads;
import com.thinkfree.drive.api.v1.resource.version.response.ResourceVersionListResponse;
import com.thinkfree.drive.application.file.info.FileStreamInfo;
import com.thinkfree.drive.application.resource.info.ResourceDownloadLinkInfo;
import com.thinkfree.drive.application.version.info.VersionListInfo;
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

    /** 파일 이름만 정한 200 응답 — 본문 스레드가 파일을 열어 타입·길이를 채우고 보낸다(StreamingDownloads) */
    default ResponseEntity<StreamingResponseBody> toStreamingResponse(
            FileStreamInfo info, HttpServletResponse response) {
        return StreamingDownloads.of(info.fileName(), info.opener(), response);
    }
}
