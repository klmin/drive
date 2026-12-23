package com.stowbase.share.result;

import com.stowbase.share.enums.ShareCleanupAction;

public record ShareMoveImpactResult
(
    ShareCleanupAction shareCleanupAction
)
{
}
