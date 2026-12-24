package com.stowbase.drive.application.version;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

import com.stowbase.common.exception.ApiRuntimeException;
import com.stowbase.content.malware.exception.MalwareBlockedException;
import com.stowbase.drive.application.version.converter.VersionCommandConverter;
import com.stowbase.drive.file.write.orchestrator.FileWriteOrchestrator;
import com.stowbase.drive.resource.version.data.ResourceVersionWithResourceData;
import com.stowbase.drive.resource.version.exception.ResourceVersionErrorCode;
import com.stowbase.drive.resource.version.service.ResourceVersionFindService;
import com.stowbase.drive.storage.exception.StorageErrorCode;
import com.stowbase.drive.storage.exception.StorageException;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mapstruct.factory.Mappers;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
@DisplayName("버전 복원 — 막힌 내용은 실패가 아니라 거절로 답한다")
class VersionRestoreRejectionTest {

    private static final int OWNER = 1;

    @Spy
    private VersionCommandConverter versionCommandConverter = Mappers.getMapper(VersionCommandConverter.class);

    @Mock
    private ResourceVersionFindService resourceVersionFindService;

    @Mock
    private FileWriteOrchestrator fileWriteOrchestrator;

    @InjectMocks
    private VersionUseCase versionUseCase;

    @BeforeEach
    void setUp() {
        var version = mock(ResourceVersionWithResourceData.class);
        given(version.getVersionSizeByte()).willReturn(10L);
        given(version.getVersionResourceSaveName()).willReturn("version-key");
        given(resourceVersionFindService.findResourceVersionWithResource(any())).willReturn(version);
    }

    @Test
    @DisplayName("악성코드로 막힌 버전이면 MALWARE_DETECTED 그대로")
    void blockedContent() {
        var blocked = MalwareBlockedException.detected(List.of("version-key"));
        given(fileWriteOrchestrator.write(any(), anyInt())).willThrow(blocked);

        assertThatThrownBy(() -> versionUseCase.restoreVersion(10L, 20L, null, OWNER))
                .isSameAs(blocked);
    }

    @Test
    @DisplayName("스토리지 오류면 RESTORE_FAIL")
    void storageFailure() {
        given(fileWriteOrchestrator.write(any(), anyInt()))
                .willThrow(StorageException.type(StorageErrorCode.NO_SUCH_KEY));

        assertThatThrownBy(() -> versionUseCase.restoreVersion(10L, 20L, null, OWNER))
                .isInstanceOfSatisfying(
                        ApiRuntimeException.class,
                        e -> assertThat(e.getCode()).isEqualTo(ResourceVersionErrorCode.RESTORE_FAIL));
    }
}
