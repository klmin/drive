package com.thinkfree.drive.application.version;

import com.thinkfree.drive.application.file.info.FileStreamInfo;
import com.thinkfree.drive.application.resource.info.ResourceDownloadLinkInfo;
import com.thinkfree.drive.application.version.command.VersionDownloadCommand;
import com.thinkfree.drive.application.version.converter.VersionCommandConverter;
import com.thinkfree.drive.download.service.DownloadTokenAccessGuard;
import com.thinkfree.drive.download.service.DownloadTokenService;
import com.thinkfree.drive.malware.guard.MalwareGuard;
import com.thinkfree.drive.resource.version.service.ResourceVersionFindService;
import com.thinkfree.drive.storage.service.StorageService;
import com.thinkfree.drive.util.MapStructUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * 진입점 공용 버전 다운로드 usecase — 버전 스트림 작성·다운로드 토큰 발급
 * (전송 결합분 분리, FileDownloadUseCase 등가 패턴).
 * 스트림은 FileStreamInfo(전송 중립)로 반환한다 — 스토리지는 여기서 열지 않고, 어댑터가 본문 스레드에서 연다(StreamingDownloads).
 * 다운로드 URL 조립은 어댑터의 converter 책임이다.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class VersionDownloadUseCase {

    private final VersionCommandConverter versionCommandConverter;
    private final ResourceVersionFindService resourceVersionFindService;
    private final StorageService storageService;
    private final DownloadTokenService downloadTokenService;
    private final DownloadTokenAccessGuard downloadTokenAccessGuard;
    private final MalwareGuard malwareGuard;

    public FileStreamInfo download(VersionDownloadCommand command, int requestUserSeq) {
        int userSeq = MapStructUtil.resolveUserSeq(command.sharedByUserSeq(), requestUserSeq);
        var query = versionCommandConverter.toFindQuery(command.resourceVersionSeq(), command.resourceSeq(), userSeq);
        var data = resourceVersionFindService.findResourceVersionWithResource(query);
        malwareGuard.checkDeliverable(userSeq, data.getVersionResourceSaveName(), data.getResourceName());
        String storageKey = data.getVersionResourceSaveName();
        return new FileStreamInfo(data.getResourceName(), range -> storageService.getFileData(storageKey, range));
    }

    public FileStreamInfo downloadByToken(String token, String clientIp) {
        var payload = downloadTokenService.validateAndParseVersion(token);
        downloadTokenAccessGuard.check(
                payload.resourceSeq(),
                payload.sharedByUserSeq(),
                payload.requestUserSeq(),
                Boolean.TRUE.equals(payload.ipExempt()) ? null : clientIp);

        var command = new VersionDownloadCommand(
                payload.resourceSeq(), payload.resourceVersionSeq(), payload.sharedByUserSeq());
        return download(command, payload.requestUserSeq());
    }

    public ResourceDownloadLinkInfo createSignedUrl(VersionDownloadCommand command, int requestUserSeq) {

        int userSeq = MapStructUtil.resolveUserSeq(command.sharedByUserSeq(), requestUserSeq);

        // 1) 버전 존재 + 권한 체크 (DB 기반)
        var query = versionCommandConverter.toFindQuery(command.resourceVersionSeq(), command.resourceSeq(), userSeq);
        var data = resourceVersionFindService.findResourceVersionWithResource(query);
        malwareGuard.checkDeliverable(userSeq, data.getVersionResourceSaveName(), data.getResourceName());

        // 2) 토큰 발급 (HMAC 기반 signed payload) — 다운로드 URL 조립은 어댑터가 한다
        String token = downloadTokenService.createSignedUrlForVersion(
                command.resourceSeq(), command.resourceVersionSeq(), command.sharedByUserSeq(), requestUserSeq);

        return new ResourceDownloadLinkInfo(token);
    }
}
