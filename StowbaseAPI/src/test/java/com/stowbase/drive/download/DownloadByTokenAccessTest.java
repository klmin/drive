package com.stowbase.drive.download;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.stowbase.common.exception.ApiRuntimeException;
import com.stowbase.common.ratelimit.HeavyApiRateLimitGuard;
import com.stowbase.drive.application.file.FileDownloadUseCase;
import com.stowbase.drive.application.folder.FolderDownloadUseCase;
import com.stowbase.drive.application.resource.ResourceDownloadUseCase;
import com.stowbase.drive.application.version.VersionDownloadUseCase;
import com.stowbase.drive.download.service.DownloadTokenAccessGuard;
import com.stowbase.drive.download.service.DownloadTokenService;
import com.stowbase.drive.download.token.DownloadPayload;
import com.stowbase.drive.download.token.MultiDownloadPayload;
import com.stowbase.drive.download.token.MultiDownloadPayload.DownloadItem;
import com.stowbase.drive.download.token.VersionDownloadPayload;
import com.stowbase.drive.permission.enums.PermissionErrorCode;
import com.stowbase.drive.resource.service.ResourceFindService;
import com.stowbase.drive.resource.version.service.ResourceVersionFindService;
import com.stowbase.drive.storage.service.StorageService;
import com.stowbase.identity.apikey.data.ApiKeyRef;
import java.util.LinkedHashSet;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
@DisplayName("다운로드 링크 — 권한 재확인이 거절하면 파일을 조회하지도 열지도 않는다")
class DownloadByTokenAccessTest {

    private static final String IP = "203.0.113.7";
    private static final ApiKeyRef KEY = new ApiKeyRef(5, "hash");

    @Mock
    private DownloadTokenService tokenService;

    @Mock
    private DownloadTokenAccessGuard accessGuard;

    @Mock
    private ResourceFindService resourceFindService;

    @Mock
    private ResourceVersionFindService versionFindService;

    @Mock
    private StorageService storageService;

    @Mock
    private HeavyApiRateLimitGuard rateLimitGuard;

    @InjectMocks
    private FileDownloadUseCase files;

    @InjectMocks
    private VersionDownloadUseCase versions;

    @InjectMocks
    private FolderDownloadUseCase folders;

    @InjectMocks
    private ResourceDownloadUseCase resources;

    @BeforeEach
    void deny() {
        lenient()
                .when(accessGuard.checkRequester(any(), anyInt(), any(), any()))
                .thenThrow(ApiRuntimeException.type(PermissionErrorCode.ACCESS_DENIED));
        lenient()
                .doThrow(ApiRuntimeException.type(PermissionErrorCode.ACCESS_DENIED))
                .when(accessGuard)
                .check(any(), any(), anyInt(), any(), any());
    }

    @Test
    @DisplayName("파일 링크")
    void file() {
        given(tokenService.validateAndParse("dt")).willReturn(new DownloadPayload(10L, 3, 3, 7, Long.MAX_VALUE, null));

        assertDenied(() -> files.downloadByToken("dt", IP), null);
    }

    @Test
    @DisplayName("버전 링크")
    void version() {
        given(tokenService.validateAndParseVersion("dt"))
                .willReturn(new VersionDownloadPayload(10L, 1L, 3, 7, Long.MAX_VALUE, KEY));

        assertDenied(() -> versions.downloadByToken("dt", IP), KEY);
    }

    @Test
    @DisplayName("폴더 링크 — 발급한 API Key 를 넘긴다")
    void folder() {
        given(tokenService.validateAndParse("dt")).willReturn(new DownloadPayload(10L, 3, 3, 7, Long.MAX_VALUE, KEY));

        assertDenied(() -> folders.downloadByToken("dt", IP), KEY);
    }

    @Test
    @DisplayName("여러 항목 링크 — 항목 주인·발급한 API Key·IP 를 넘긴다")
    void multi() {
        var items = new LinkedHashSet<>(List.of(new DownloadItem(3, 10L), new DownloadItem(3, 11L)));
        given(tokenService.validateAndParseMulti("dt"))
                .willReturn(new MultiDownloadPayload(items, 7, Long.MAX_VALUE, KEY));

        assertThatThrownBy(() -> resources.downloadMultiByToken("dt", IP)).isInstanceOf(ApiRuntimeException.class);
        verify(accessGuard).checkRequester(List.of(3), 7, KEY, IP);
        verifyNoInteractions(resourceFindService, storageService);
    }

    private void assertDenied(org.assertj.core.api.ThrowableAssert.ThrowingCallable download, ApiKeyRef checkedKey) {
        assertThatThrownBy(download).isInstanceOf(ApiRuntimeException.class);
        verify(accessGuard).check(10L, 3, 7, checkedKey, IP);
        verifyNoInteractions(resourceFindService, versionFindService, storageService);
    }
}
