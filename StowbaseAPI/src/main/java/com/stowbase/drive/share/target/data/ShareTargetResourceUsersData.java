package com.stowbase.drive.share.target.data;

import java.util.List;
import lombok.*;

@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class ShareTargetResourceUsersData {
    private Long resourceSeq;
    private String resourceName;
    private List<Integer> targetUsers;
}
