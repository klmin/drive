package com.stowbase.notification.email.dto;

import com.stowbase.drive.resource.enums.ResourceType;
import java.util.List;
import java.util.Locale;
import lombok.Builder;
import lombok.Getter;

@Builder
@Getter
public class ShareTargetAddedEmailDto {
    private Integer tenantSeq;
    private String requestUserId;
    private String requestUserName;
    private ResourceType resourceType;
    private String resourceName;
    private List<String> recipientEmails;
    private Locale locale;
}
