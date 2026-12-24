package com.stowbase.drive.share.data;

import java.util.List;
import lombok.*;

@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class UnsharedResourceData {
    private Integer sharedByUserSeq;
    private List<UnsharedResourceItem> unsharedResources;
}
