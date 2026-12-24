package com.stowbase.drive.adapter.in.web.file.converter;

import com.stowbase.common.file.download.StreamingDownloads;
import com.stowbase.common.response.DownloadLinkResponse;
import com.stowbase.content.thumbnail.model.Thumbnail;
import com.stowbase.drive.adapter.in.web.file.response.FileCopyResponse;
import com.stowbase.drive.adapter.in.web.file.response.FileRenameResponse;
import com.stowbase.drive.adapter.in.web.file.response.FileUploadResponse;
import com.stowbase.drive.application.file.info.FileCopyInfo;
import com.stowbase.drive.application.file.info.FileStreamInfo;
import com.stowbase.drive.application.file.info.FileUploadInfo;
import com.stowbase.drive.application.resource.info.ResourceDownloadLinkInfo;
import com.stowbase.drive.application.resource.info.ResourceRenameInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.mapstruct.Mapper;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

/**
 * application Info → 웹 응답 변환 전담. 다운로드 URL 조립·StreamingResponseBody 복원은 어댑터 몫(FolderResponseConverter 등가).
 */
@Mapper(componentModel = "spring")
public interface FileResponseConverter {

    FileUploadResponse toUploadResponse(FileUploadInfo info);

    FileRenameResponse toRenameResponse(ResourceRenameInfo info);

    FileCopyResponse toCopyResponse(FileCopyInfo info);

    default DownloadLinkResponse toDownloadLinkResponse(ResourceDownloadLinkInfo info) {
        return DownloadLinkResponse.File(info.downloadToken());
    }

    /** 파일 이름만 정한 200 응답 — 본문 스레드가 파일을 열어 타입·길이를 채우고 보낸다(StreamingDownloads) */
    default ResponseEntity<StreamingResponseBody> toStreamingResponse(
            FileStreamInfo info, HttpServletResponse response) {
        return StreamingDownloads.of(info.fileName(), info.opener(), response);
    }

    /** 이어받기(Range)까지 지원하는 응답 — 다운로드 링크(토큰)용 */
    default ResponseEntity<StreamingResponseBody> toResumableResponse(
            FileStreamInfo info, HttpServletRequest request, HttpServletResponse response) {
        return StreamingDownloads.resumable(info.fileName(), info.opener(), request, response);
    }

    /** 브라우저가 매번 확인하게 한다(no-cache) — 권한을 잃으면 저장해 둔 것도 보이지 않는다 */
    default ResponseEntity<byte[]> toThumbnailResponse(Thumbnail thumbnail) {
        return switch (thumbnail.status()) {
            case READY ->
                ResponseEntity.ok()
                        .contentType(MediaType.IMAGE_JPEG)
                        .cacheControl(CacheControl.noCache().cachePrivate())
                        .eTag(thumbnail.etag())
                        .body(thumbnail.image());
            case PENDING -> ResponseEntity.accepted().build();
            case UNAVAILABLE -> ResponseEntity.noContent().build();
        };
    }
}
