package com.stowbase.drive.postprocess.upload.dto;

import java.time.Instant;
import lombok.Builder;
import lombok.Getter;

@Getter
@Builder
public class SharingUploadNotifyDto {
    private Long parentFolderSeq;
    private Long resourceSeq;
    private String folderName;
    private String fileName;
    private Integer userSeq;
    private String userName;
    private Integer actorUserSeq;
    private Instant occurredDatetime;
    private Boolean isDelete;
}
