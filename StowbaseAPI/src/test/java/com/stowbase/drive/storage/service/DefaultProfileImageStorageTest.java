package com.stowbase.drive.storage.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;

import com.stowbase.common.exception.ApiRuntimeException;
import com.stowbase.common.file.model.FileData;
import com.stowbase.common.file.model.FileRange;
import com.stowbase.drive.storage.exception.StorageErrorCode;
import com.stowbase.drive.storage.exception.StorageException;
import com.stowbase.identity.user.exception.UserErrorCode;
import java.io.InputStream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;

@ExtendWith(MockitoExtension.class)
@DisplayName("DefaultProfileImageStorage — 스토리지 오류를 프로필 오류로 바꾼다")
class DefaultProfileImageStorageTest {

    private static final String KEY = "profile/1/a.png";
    private static final MockMultipartFile IMAGE = new MockMultipartFile("image", new byte[] {1});

    @Mock
    private StorageService storageService;

    @InjectMocks
    private DefaultProfileImageStorage storage;

    @Test
    @DisplayName("업로드 실패는 PROFILE_UPLOAD_FAIL")
    void uploadFailure() {
        willThrow(StorageException.type(StorageErrorCode.DOWNLOAD_FAILED))
                .given(storageService)
                .upload(IMAGE, KEY);

        assertThatThrownBy(() -> storage.upload(IMAGE, KEY))
                .isInstanceOfSatisfying(
                        ApiRuntimeException.class,
                        e -> assertThat(e.getCode()).isEqualTo(UserErrorCode.PROFILE_UPLOAD_FAIL));
    }

    @Test
    @DisplayName("삭제 실패는 PROFILE_DELETE_FAIL")
    void deleteFailure() {
        willThrow(StorageException.type(StorageErrorCode.DOWNLOAD_FAILED))
                .given(storageService)
                .delete(KEY);

        assertThatThrownBy(() -> storage.delete(KEY))
                .isInstanceOfSatisfying(
                        ApiRuntimeException.class,
                        e -> assertThat(e.getCode()).isEqualTo(UserErrorCode.PROFILE_DELETE_FAIL));
    }

    @Test
    @DisplayName("열기는 구간까지 그대로 넘기고, 스토리지 오류(객체 없음 → 404)도 그대로 던진다")
    void open() {
        FileRange range = FileRange.of("bytes=0-1");
        FileData data = new FileData("image/png", InputStream.nullInputStream(), 0);
        given(storageService.getFileData(KEY, range)).willReturn(data);
        StorageException missing = StorageException.type(StorageErrorCode.NO_SUCH_KEY);
        given(storageService.getFileData(KEY, null)).willThrow(missing);

        assertThat(storage.open(KEY, range)).isSameAs(data);
        assertThatThrownBy(() -> storage.open(KEY, null)).isSameAs(missing);
    }
}
