package com.thinkfree.drive.docai.qa;

import com.thinkfree.drive.partition.PartitionKey;
import com.thinkfree.drive.permission.enums.SharePermissionType;
import com.thinkfree.drive.permission.service.ResourcePermissionFindService;
import lombok.RequiredArgsConstructor;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 리소스 화면과 같은 규칙(@CheckResourcePermission VIEW)으로 다시 본다 — 소유자면 통과, 아니면 가장 가까운 공유의 보기 권한.
 * 휴지통·삭제된 리소스는 권한 조회에서 빠진다(isDelete=false).
 */
@RequiredArgsConstructor
public class ResourcePermissionAccessGuard implements DocumentAccessGuard {

    private final ResourcePermissionFindService permissionFindService;

    @Override
    public Set<PartitionKey> viewable(int requestUserSeq, Collection<PartitionKey> keys) {
        if (keys.isEmpty()) {
            return Set.of();
        }
        return permissionFindService.findResourcesPermissionMap(requestUserSeq, List.copyOf(keys), false)
                                    .entrySet().stream()
                                    .filter(e -> Boolean.TRUE.equals(e.getValue().getIsOwner()) || SharePermissionType.VIEW.has(e.getValue().getPermissions()))
                                    .map(Map.Entry::getKey)
                                    .collect(Collectors.toUnmodifiableSet());
    }
}
