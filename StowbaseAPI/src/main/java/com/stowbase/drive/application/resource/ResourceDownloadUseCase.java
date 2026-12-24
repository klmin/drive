package com.stowbase.drive.application.resource;

import com.stowbase.audit.aspect.annotation.AuditLog;
import com.stowbase.audit.enums.EventName;
import com.stowbase.common.constants.StowbaseConstants;
import com.stowbase.common.ratelimit.HeavyApiRateLimitGuard;
import com.stowbase.common.util.DateUtil;
import com.stowbase.common.util.StringUtil;
import com.stowbase.content.malware.guard.MalwareGuard;
import com.stowbase.drive.application.resource.command.ResourceDownloadCommand;
import com.stowbase.drive.application.resource.converter.ResourceCommandConverter;
import com.stowbase.drive.application.resource.converter.ResourceToZipEntryConverter;
import com.stowbase.drive.application.resource.info.ResourceDownloadLinkInfo;
import com.stowbase.drive.application.resource.info.ResourceZipStreamInfo;
import com.stowbase.drive.download.service.DownloadTokenAccessGuard;
import com.stowbase.drive.download.service.DownloadTokenService;
import com.stowbase.drive.download.token.MultiDownloadPayload;
import com.stowbase.drive.partition.PartitionKey;
import com.stowbase.drive.permission.enums.SharePermissionType;
import com.stowbase.drive.permission.service.ResourcePermissionService;
import com.stowbase.drive.permission.support.RequestActor;
import com.stowbase.drive.resource.audit.ResourceAuditService;
import com.stowbase.drive.resource.data.ResourceHierarchyData;
import com.stowbase.drive.resource.service.ResourceFindService;
import com.stowbase.drive.resource.util.ResourceUtil;
import com.stowbase.drive.storage.service.StorageService;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * 진입점 공용 다운로드 usecase — zip 스트림 작성과 다운로드 토큰 발급.
 * 스트림은 ResourceZipStreamInfo.Writer(전송 중립)로 반환하며, StreamingResponseBody 래핑과
 * 다운로드 URL 조립은 각 어댑터의 converter 책임이다.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class ResourceDownloadUseCase {

    private final ResourceCommandConverter resourceCommandConverter;
    private final ResourceToZipEntryConverter resourceToZipEntryConverter;
    private final ResourceFindService resourceFindService;
    private final StorageService storageService;
    private final ResourcePermissionService resourcePermissionService;
    private final DownloadTokenService downloadTokenService;
    private final DownloadTokenAccessGuard downloadTokenAccessGuard;
    private final ResourceAuditService resourceAuditService;
    private final HeavyApiRateLimitGuard heavyApiRateLimitGuard;
    private final MalwareGuard malwareGuard;

    public ResourceZipStreamInfo download(ResourceDownloadCommand command, int requestUserSeq) {
        var hierarchy = resolveHierarchy(command, requestUserSeq);
        malwareGuard.checkDeliverable(requestUserSeq, MalwareGuard.Content.files(hierarchy));
        var entries = resourceToZipEntryConverter.toDownloadZipEntries(hierarchy);
        var now = DateUtil.format(Instant.now(), StowbaseConstants.YYYYMMDD_HHMMSS);
        var zipName = StringUtil.append(
                StowbaseConstants.DEFAULT_ZIP_NAME, StowbaseConstants.HYPHEN, now, StowbaseConstants.ZIP_EXTENSION);
        var zipStream = ResourceUtil.createZipStream(entries, storageService::getFileData);
        return new ResourceZipStreamInfo(zipName, zipStream::writeTo);
    }

    public ResourceZipStreamInfo downloadMultiByToken(String token, String clientIp) {

        var payload = downloadTokenService.validateAndParseMulti(token);
        heavyApiRateLimitGuard.checkZipDownloadToken(token);

        int requestUserSeq = payload.requestUserSeq();
        downloadTokenAccessGuard.checkRequester(
                payload.rl().stream()
                        .map(MultiDownloadPayload.DownloadItem::ss)
                        .distinct()
                        .toList(),
                requestUserSeq,
                payload.apiKey(),
                clientIp);
        List<ResourceDownloadCommand.DownloadItem> items = payload.rl().stream()
                .map(it -> new ResourceDownloadCommand.DownloadItem(it.ss(), it.rs()))
                .toList();

        return download(new ResourceDownloadCommand(items), requestUserSeq);
    }

    @AuditLog
    public ResourceDownloadLinkInfo createSignedUrl(
            ResourceDownloadCommand command, int requestUserSeq, boolean anonymous) {
        // 1) 파일 존재 + 권한 체크 (DB 기반)
        var sharedItems = command.items().stream()
                .filter(item -> requestUserSeq != item.sharedByUserSeq())
                .toList();
        if (!sharedItems.isEmpty()) {
            var sharedPartitionKeys = sharedItems.stream()
                    .map(d -> new PartitionKey(d.sharedByUserSeq(), d.resourceSeq()))
                    .toList();
            resourcePermissionService.checkPermissions(
                    SharePermissionType.DOWNLOAD,
                    sharedPartitionKeys,
                    RequestActor.of(requestUserSeq, anonymous),
                    null);
        }
        var hierarchy = resolveHierarchy(command, requestUserSeq);
        malwareGuard.checkDeliverable(requestUserSeq, MalwareGuard.Content.files(hierarchy));

        // 사용자가 직접 선택한 항목(depth=0)만 fan-out. 폴더 선택 시 딸려온 하위 파일/폴더(depth>0)는 대상 아님.
        var auditTargets =
                hierarchy.stream().filter(item -> item.getDepth() == 0).toList();
        resourceAuditService.recordAll(
                auditTargets,
                requestUserSeq,
                item -> item.getIsFolder() ? EventName.FOLDER_DOWNLOAD : EventName.FILE_DOWNLOAD);

        // 2) 토큰 발급 — 다운로드 URL 조립은 어댑터가 한다
        var tokenItems = command.items().stream()
                .map(it -> new MultiDownloadPayload.DownloadItem(it.sharedByUserSeq(), it.resourceSeq()))
                .collect(Collectors.toCollection(LinkedHashSet::new));
        return new ResourceDownloadLinkInfo(downloadTokenService.createSignedUrlForMulti(tokenItems, requestUserSeq));
    }

    private List<ResourceHierarchyData> resolveHierarchy(ResourceDownloadCommand command, int requestUserSeq) {
        boolean hasSharedItems = command.items().stream().anyMatch(item -> requestUserSeq != item.sharedByUserSeq());

        if (!hasSharedItems) {
            var resourceSeqList = command.items().stream()
                    .map(ResourceDownloadCommand.DownloadItem::resourceSeq)
                    .toList();
            return resourceFindService.findResourceHierarchy(
                    resourceCommandConverter.toHierarchyQuery(resourceSeqList, requestUserSeq));
        }

        var partitionKeys = command.items().stream()
                .map(d -> new PartitionKey(d.sharedByUserSeq(), d.resourceSeq()))
                .toList();
        return resourceFindService.findResourceHierarchyByPartitionKeys(partitionKeys, null);
    }
}
