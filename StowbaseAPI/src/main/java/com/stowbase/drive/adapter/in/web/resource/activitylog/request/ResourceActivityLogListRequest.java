package com.stowbase.drive.adapter.in.web.resource.activitylog.request;

import com.stowbase.drive.permission.aspect.PermissionAwareResource;
import org.springframework.web.bind.annotation.PathVariable;

public record ResourceActivityLogListRequest(@PathVariable Long resourceSeq, Integer ss)
        implements PermissionAwareResource {
    @Override
    public Integer sharedByUserSeq() {
        return ss;
    }
}
