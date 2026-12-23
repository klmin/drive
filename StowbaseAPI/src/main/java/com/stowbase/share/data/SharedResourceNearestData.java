package com.stowbase.share.data;

import com.stowbase.resource.enums.ResourceType;
import com.stowbase.share.enums.ShareType;
import lombok.*;

@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class SharedResourceNearestData {
    private Long shareSeq;
    private ShareType shareType;
    private Long resourceSeq;
    private Long rootResourceSeq;
    private ResourceType resourceType;
}
