package com.stowbase.drive.share.data;

import com.stowbase.identity.user.enums.UserStatus;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.*;

@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class ShareWithTargetsData {

    private Long shareSeq;
    private Integer userSeq;
    private Long resourceSeq;
    private String shareType;
    private Boolean canView;
    private Boolean canEdit;
    private Boolean canDownload;
    private Boolean canUpload;
    private Boolean canDelete;
    private Boolean canShare;
    private String password;
    private Boolean isPasswordEnabled;
    private Instant expireDate;
    private List<ShareTargetItem> targets;

    /** 지금 대상 사용자 */
    public Set<Integer> targetUserSeqs() {
        return targets == null
                ? Set.of()
                : targets.stream().map(ShareTargetItem::getUserSeq).collect(Collectors.toUnmodifiableSet());
    }

    @Getter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor(access = AccessLevel.PRIVATE)
    public static class ShareTargetItem {
        private Long shareTargetSeq;
        private Integer userSeq;
        private String userId;
        private String userName;
        private UserStatus userStatus;
        private Integer tenantSeq;
        private String tenantName;
        private Boolean canView;
        private Boolean canEdit;
        private Boolean canDownload;
        private Boolean canUpload;
        private Boolean canDelete;
        private Boolean canShare;
    }
}
