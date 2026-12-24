package com.stowbase.drive.resource.version.dto;

import java.time.Instant;
import lombok.Builder;
import lombok.Getter;

@Builder
@Getter
public class ResourceVersionSaveDto {
    private Integer userSeq;
    private Long resourceSeq;
    private Integer ownerSeq;
    private String resourceSaveName;
    private Integer versionNumber;
    private Long sizeByte;
    private Instant versionRegisterDate;
    private Integer registerUserSeq;
}
