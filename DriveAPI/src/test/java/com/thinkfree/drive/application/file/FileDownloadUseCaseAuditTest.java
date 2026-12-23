package com.thinkfree.drive.application.file;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.thinkfree.drive.application.file.command.FileDownloadCommand;
import com.thinkfree.drive.application.file.converter.FileCommandConverter;
import com.thinkfree.drive.auditlog.enums.EventName;
import com.thinkfree.drive.auditlog.service.ResourceAuditService;
import com.thinkfree.drive.common.AuditMockTest;
import com.thinkfree.drive.common.file.model.FileData;
import com.thinkfree.drive.common.file.model.FileRange;
import com.thinkfree.drive.download.service.DownloadTokenAccessGuard;
import com.thinkfree.drive.download.service.DownloadTokenService;
import com.thinkfree.drive.malware.guard.MalwareGuard;
import com.thinkfree.drive.resource.data.ResourceDetailData;
import com.thinkfree.drive.resource.service.ResourceFindService;
import com.thinkfree.drive.storage.service.StorageService;
import java.io.ByteArrayInputStream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Mockito;

/**
 * FileDownloadUseCase가 기록하는 FILE_PREVIEW·FILE_DOWNLOAD 감사 로그 기록 호출 테스트.
 * (구 api/v1 FileUseCaseAuditTest에서 다운로드 분리 이사분)
 */
@DisplayName("FileDownloadUseCase(FILE_PREVIEW·FILE_DOWNLOAD) 감사 로그 기록 호출 테스트")
class FileDownloadUseCaseAuditTest extends AuditMockTest {

    private static final int USER = 5;

    @Mock
    private FileCommandConverter fileCommandConverter;

    @Mock
    private ResourceFindService resourceFindService;

    @Mock
    private StorageService storageService;

    @Mock
    private DownloadTokenService downloadTokenService;

    @Mock
    private DownloadTokenAccessGuard downloadTokenAccessGuard;

    @Mock
    private ResourceAuditService resourceAuditService;

    @Mock
    private MalwareGuard malwareGuard;

    @InjectMocks
    private FileDownloadUseCase fileDownloadUseCase;

    private ResourceDetailData resourceMock(long seq, String name) {
        ResourceDetailData r = Mockito.mock(ResourceDetailData.class);
        given(r.getResourceSeq()).willReturn(seq);
        given(r.getResourceName()).willReturn(name);
        given(r.getParentFolderSeq()).willReturn(10L);
        given(r.getResourceSaveName()).willReturn("savekey");
        return r;
    }

    // EventName: FILE_PREVIEW
    @Test
    @DisplayName("view - FILE_PREVIEW 기록")
    void view_recordsFilePreview() {
        ResourceDetailData resource = resourceMock(101L, "미리보기.pdf");
        given(resourceFindService.findDetail(any())).willReturn(resource);

        fileDownloadUseCase.view(new FileDownloadCommand(101L, null), USER);

        verify(resourceAuditService).record(EventName.FILE_PREVIEW, resource, USER);
    }

    // EventName: FILE_OPEN (인텔릭트 본문 로드)
    @Test
    @DisplayName("open - FILE_OPEN 기록")
    void open_recordsFileOpen() {
        ResourceDetailData resource = resourceMock(102L, "노트.tfi");
        given(resourceFindService.findDetail(any())).willReturn(resource);

        fileDownloadUseCase.open(new FileDownloadCommand(102L, null), USER);

        verify(resourceAuditService).record(EventName.FILE_OPEN, resource, USER);
    }

    @Test
    @DisplayName("download - 스토리지는 여기서 열지 않고, 넘긴 opener 를 열 때만 GetObject 한다")
    void download_opensStorageOnlyThroughOpener() {
        ResourceDetailData resource = resourceMock(104L, "큰파일.bin");
        given(resourceFindService.findDetail(any())).willReturn(resource);
        FileData stored = new FileData("application/octet-stream", new ByteArrayInputStream(new byte[] {1}), 1L);
        FileRange range = FileRange.of("bytes=0-");
        given(storageService.getFileData("savekey", range)).willReturn(stored);

        var info = fileDownloadUseCase.download(new FileDownloadCommand(104L, null), USER);

        verifyNoInteractions(storageService);
        assertThat(info.fileName()).isEqualTo("큰파일.bin");
        assertThat(info.opener().open(range)).isSameAs(stored);
    }

    @Test
    @DisplayName("download - 감사 로그 미기록")
    void download_recordsNothing() {
        ResourceDetailData resource = resourceMock(103L, "파일.txt");
        given(resourceFindService.findDetail(any())).willReturn(resource);

        fileDownloadUseCase.download(new FileDownloadCommand(103L, null), USER);

        verifyNoInteractions(resourceAuditService);
    }

    // EventName: FILE_DOWNLOAD (다운로드 signed URL 발급)
    @Test
    @DisplayName("createSignedUrl - FILE_DOWNLOAD 기록")
    void createSignedUrl_recordsFileDownload() {
        ResourceDetailData resource = resourceMock(103L, "다운로드.zip");
        given(resourceFindService.findDetail(any())).willReturn(resource);
        given(downloadTokenService.createSignedUrl(any(), anyInt(), any(), anyInt()))
                .willReturn("token");

        fileDownloadUseCase.createSignedUrl(new FileDownloadCommand(103L, null), USER);

        verify(resourceAuditService).record(EventName.FILE_DOWNLOAD, resource, USER);
    }
}
