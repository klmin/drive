package com.stowbase.drive.weboffice.dto;

import com.stowbase.drive.resource.enums.ResourceType;
import java.time.Instant;
import lombok.Builder;
import lombok.Getter;

@Builder
@Getter
public class WebOfficeInfoResult {
    private ResourceType resourceType;
    private String resourceName;
    private Instant updateDate;
    private Boolean read;
    private Boolean write;
    private Boolean locked;
    private String loginUserName;
    private long sizeByte;
    private String profileImage;
    private String cursorColor;
    private int currentVersionNumber;
}
