package com.stowbase.drive.application.file;

import com.stowbase.common.util.MapStructUtil;
import com.stowbase.content.malware.guard.MalwareGuard;
import com.stowbase.content.thumbnail.model.Thumbnail;
import com.stowbase.content.thumbnail.service.ThumbnailService;
import com.stowbase.drive.application.file.command.FileDownloadCommand;
import com.stowbase.drive.application.file.converter.FileCommandConverter;
import com.stowbase.drive.resource.service.ResourceFindService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** 파일 썸네일 — 항목을 고를 때마다 불리므로 감사 로그(미리보기·차단)를 남기지 않는다 */
@Service
@RequiredArgsConstructor
public class FileThumbnailUseCase {

    private final FileCommandConverter fileCommandConverter;
    private final ResourceFindService resourceFindService;
    private final MalwareGuard malwareGuard;
    private final ThumbnailService thumbnailService;

    public Thumbnail find(FileDownloadCommand command, int requestUserSeq) {
        int userSeq = MapStructUtil.resolveUserSeq(command.sharedByUserSeq(), requestUserSeq);
        var resource =
                resourceFindService.findDetail(fileCommandConverter.toFindQuery(command.resourceSeq(), userSeq, null));
        String storageKey = resource.getResourceSaveName();
        if (storageKey == null || !malwareGuard.isDeliverable(userSeq, storageKey)) {
            return Thumbnail.UNAVAILABLE;
        }
        return thumbnailService.find(userSeq, command.resourceSeq(), storageKey, resource.getExt());
    }
}
