package com.stowbase.notification.email.dto;

import java.util.Locale;
import lombok.Builder;
import lombok.Getter;

@Builder
@Getter
public class UserPasswordResetEmailDto {
    private Integer tenantSeq;
    private String toEmail;
    private String userName;
    private String serviceName;
    private String resetLink;
    private Locale locale;
    private String logoUrl;
}
