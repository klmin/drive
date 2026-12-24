package com.stowbase.drive.resource.version.data;

import com.stowbase.drive.resource.version.enums.ResourceVersionType;
import com.stowbase.identity.user.enums.UserStatus;
import java.time.Instant;
import lombok.*;

@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class ResourceVersionData {
    private Long resourceVersionSeq;
    private Integer userSeq;
    private String userName;
    private Integer tenantSeq;
    private String tenantName;
    private Long resourceSeq;
    private Integer versionNumber;
    private Long sizeByte;
    private ResourceVersionType versionType;
    private Integer ownerSeq;
    private String ownerName;
    private UserStatus ownerStatus;
    private Integer ownerTenantSeq;
    private String ownerTenantName;
    private Instant versionRegisterDate;
}
