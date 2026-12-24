package com.stowbase.drive.share.service.impl;

import com.stowbase.drive.resource.data.ResourceTokenAccessData;
import com.stowbase.drive.resource.service.ResourceFindService;
import com.stowbase.drive.share.enums.ShareType;
import com.stowbase.drive.share.service.ShareFindService;
import com.stowbase.identity.auth.publiclink.PublicLinkTenantFinder;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
class DefaultPublicLinkTenantFinder implements PublicLinkTenantFinder {

    private final ResourceFindService resourceFindService;
    private final ShareFindService shareFindService;

    @Override
    public Optional<Integer> findTenantSeq(String linkToken) {
        return Optional.ofNullable(resourceFindService.findResourceByShareToken(linkToken, false))
                .filter(this::isSharedByPublicLink)
                .map(ResourceTokenAccessData::getTenantSeq);
    }

    private boolean isSharedByPublicLink(ResourceTokenAccessData resource) {
        var share = shareFindService.findNearestSelfOrShareByResource(
                resource.getResourceSeq(), resource.getUserSeq(), false);
        return share != null && share.getShareType() == ShareType.PUBLIC_LINK;
    }
}
