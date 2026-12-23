package com.stowbase.share.target.query;

import com.stowbase.share.target.key.ShareTargetDeleteKey;
import java.util.Collection;
import lombok.Builder;
import lombok.Getter;

@Builder
@Getter
public class ShareTargetDeleteKeysQuery {
    private Collection<ShareTargetDeleteKey> deleteKeys;
    private Integer sharedByUserSeq;
}
