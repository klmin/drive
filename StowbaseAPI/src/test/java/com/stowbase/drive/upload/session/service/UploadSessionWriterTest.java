package com.stowbase.drive.upload.session.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.stowbase.common.exception.ApiRuntimeException;
import com.stowbase.common.file.model.FileData;
import com.stowbase.drive.quota.service.QuotaService;
import com.stowbase.drive.resource.dto.file.FileContentSource;
import com.stowbase.drive.resource.dto.file.FileUploadDto;
import com.stowbase.drive.resource.enums.ResourceSaveType;
import com.stowbase.drive.resource.result.ResourceSaveResult;
import com.stowbase.drive.storage.exception.StorageErrorCode;
import com.stowbase.drive.storage.exception.StorageException;
import com.stowbase.drive.storage.result.StoragePart;
import com.stowbase.drive.storage.service.StorageService;
import com.stowbase.drive.upload.session.data.UploadSessionData;
import com.stowbase.drive.upload.session.enums.UploadSaveType;
import com.stowbase.drive.upload.session.enums.UploadSessionFailReason;
import com.stowbase.drive.upload.session.enums.UploadSessionStatus;
import com.stowbase.drive.upload.session.exception.UploadSessionErrorCode;
import com.stowbase.drive.upload.session.properties.UploadSessionProperty;
import com.stowbase.drive.upload.session.service.UploadSessionTxService.CleanupPhase;
import com.stowbase.identity.quota.exception.QuotaErrorCode;
import com.stowbase.identity.user.service.UserFindService;
import java.io.ByteArrayInputStream;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.util.unit.DataSize;

/** 서버 내부 쓰기 — 단계 순서·실패 시 기대 상태와 정리 방식·커밋 재시도·커밋 뒤 예외 복구. */
@DisplayName("UploadSessionWriter — 세션 → 저장 → 커밋, 실패 분기")
class UploadSessionWriterTest {

    private static final int USER = 7;
    private static final int TENANT = 3;
    private static final long MIB = 1024L * 1024;
    private static final UUID ID = UUID.fromString("01900000-0000-7000-8000-000000000001");
    private static final String KEY = TENANT + "/" + ID;

    private final UploadSessionTxService tx = Mockito.mock(UploadSessionTxService.class);
    private final UploadCommitService commit = Mockito.mock(UploadCommitService.class);
    private final StorageService storage = Mockito.mock(StorageService.class);
    private final UploadContentInspector inspector = Mockito.mock(UploadContentInspector.class);
    private final UserFindService userFindService = Mockito.mock(UserFindService.class);
    private final QuotaService quotaService = Mockito.mock(QuotaService.class);
    private final UploadSessionProperty property = new UploadSessionProperty(
            Duration.ofHours(1),
            Duration.ofMinutes(30),
            Duration.ofDays(7),
            Duration.ofHours(24),
            DataSize.ofMegabytes(16),
            DataSize.ofMegabytes(32),
            DataSize.ofTerabytes(5),
            4,
            50,
            500,
            true,
            1);
    private final com.stowbase.drive.upload.session.repository.UploadLockRepository locks =
            Mockito.mock(com.stowbase.drive.upload.session.repository.UploadLockRepository.class);
    private final UploadSessionWriter writer = new UploadSessionWriter(
            tx,
            commit,
            storage,
            userFindService,
            quotaService,
            locks,
            Mockito.mock(com.stowbase.drive.resource.service.ResourceLockUnlockService.class),
            property,
            inspector);

    private final ResourceSaveResult saved = new ResourceSaveResult(
            100L, USER, null, null, null, "a.docx", KEY, null, null, null, null, null, null, null, null, null, null,
            null, null);

    @BeforeEach
    void setUp() {
        given(userFindService.findTenantSeqByUserSeq(USER)).willReturn(TENANT);
        given(tx.create(any())).willReturn(ID);
        given(locks.isTargetLive(anyInt(), any(), any(), any())).willReturn(true);
    }

    private static FileUploadDto streamDto(long size) {
        return FileUploadDto.builder()
                .userSeq(USER)
                .fileSize(size)
                .contentType("application/octet-stream")
                .originalFileName("a.docx")
                .resourceSaveType(ResourceSaveType.DUPLICATE)
                .contentSource(new FileContentSource.Stream(
                        new FileData("application/octet-stream", new ByteArrayInputStream(new byte[8]), size)))
                .build();
    }

    @Test
    @DisplayName("key 는 {tenantSeq}/{세션 ID}, 테넌트가 없으면 0/{세션 ID}")
    void storageKey() {
        assertThat(UploadSessionWriter.storageKey(3, ID)).isEqualTo(KEY);
        assertThat(UploadSessionWriter.storageKey(null, ID)).isEqualTo("0/" + ID);
    }

    @Test
    @DisplayName("32MB 미만 — key 기록 → 단일 PUT → COMPLETING → 크기 확인 → 커밋")
    void singlePut() {
        given(storage.headContentLength(KEY)).willReturn(10L);
        given(commit.commitDuplicate(eq(ID), eq(KEY), any(), eq(USER), Mockito.isNull()))
                .willReturn(saved);

        assertThat(writer.write(streamDto(10), USER)).isSameAs(saved);

        var order = inOrder(tx, storage, commit);
        order.verify(tx)
                .create(Mockito.argThat(q ->
                        q.saveType() == UploadSaveType.DUPLICATE && q.sizeByte() == 10 && q.tenantSeq() == TENANT));
        order.verify(tx).attachStorage(ID, KEY, null);
        order.verify(storage).putObject(eq(KEY), anyString(), any(), eq(10L));
        order.verify(tx).markCompleting(ID, USER);
        order.verify(storage).headContentLength(KEY);
        order.verify(commit).commitDuplicate(eq(ID), eq(KEY), any(), eq(USER), Mockito.isNull());
        verify(storage, never()).createMultipartUpload(anyString(), anyString());
    }

    @Test
    @DisplayName("32MB 이상 — 멀티파트(파트 16MB), uploadId 기록 뒤 파트마다 업로드 + 활동 시각 갱신, COMPLETING 뒤 조립")
    void multipart() {
        long size = 40 * MIB;
        given(storage.createMultipartUpload(eq(KEY), anyString())).willReturn("up-1");
        given(storage.uploadPart(eq(KEY), eq("up-1"), anyInt(), any(), anyLong()))
                .willAnswer(inv -> "e" + inv.getArgument(2));
        given(storage.headContentLength(KEY)).willReturn(size);
        given(commit.commitDuplicate(any(), any(), any(), anyInt(), any())).willReturn(saved);

        writer.write(streamDto(size), USER);

        var order = inOrder(tx, storage);
        order.verify(tx).attachStorage(ID, KEY, "up-1");
        order.verify(storage).uploadPart(eq(KEY), eq("up-1"), eq(1), any(), eq(16 * MIB));
        order.verify(tx).touch(ID);
        order.verify(storage).uploadPart(eq(KEY), eq("up-1"), eq(2), any(), eq(16 * MIB));
        order.verify(tx).touch(ID);
        order.verify(storage).uploadPart(eq(KEY), eq("up-1"), eq(3), any(), eq(8 * MIB));
        order.verify(tx).touch(ID);
        order.verify(tx).markCompleting(ID, USER);
        order.verify(storage)
                .completeMultipartUpload(
                        KEY,
                        "up-1",
                        List.of(
                                new StoragePart(1, "e1", 16 * MIB),
                                new StoragePart(2, "e2", 16 * MIB),
                                new StoragePart(3, "e3", 8 * MIB)));
        verify(storage, never()).putObject(anyString(), anyString(), any(), anyLong());
    }

    @Test
    @DisplayName("전송 중 세션이 끝나면(스케줄러 만료·취소) 활동 갱신이 실패해 남은 파트를 올리지 않는다 — 정리는 끝낸 쪽이 이미 등록")
    void stopsWhenSessionEndedDuringTransfer() {
        given(storage.createMultipartUpload(eq(KEY), anyString())).willReturn("up-1");
        given(storage.uploadPart(any(), any(), anyInt(), any(), anyLong())).willReturn("e");
        willThrow(ApiRuntimeException.type(
                        com.stowbase.drive.upload.session.exception.UploadSessionErrorCode.UPLOAD_SESSION_FAILED))
                .given(tx)
                .touch(ID);
        given(tx.fail(any(), any(), any(), any(), any())).willReturn(false);

        assertThatThrownBy(() -> writer.write(streamDto(40 * MIB), USER)).isInstanceOf(ApiRuntimeException.class);

        verify(storage, times(1)).uploadPart(any(), any(), anyInt(), any(), anyLong());
        verify(tx, never()).markCompleting(any(), anyInt());
    }

    @Test
    @DisplayName("5GiB 초과 복사 — 멀티파트 uploadId 를 만든 직후 세션에 남기고, 파트 복사마다 활동 갱신, COMPLETING 뒤 조립")
    void largeCopyRecordsUploadId() {
        long sixGiB = 6L * 1024 * MIB;
        var dto = FileUploadDto.builder()
                .userSeq(USER)
                .fileSize(sixGiB)
                .contentType("video/mp4")
                .originalFileName("v.mp4")
                .resourceSaveType(ResourceSaveType.DUPLICATE)
                .contentSource(new FileContentSource.StorageCopy("1/src"))
                .build();
        given(storage.headContentLength("1/src")).willReturn(sixGiB);
        given(storage.headContentLength(KEY)).willReturn(sixGiB);
        given(storage.createMultipartUpload(KEY, "video/mp4")).willReturn("up-copy");
        given(storage.uploadPartCopy(eq("1/src"), eq(KEY), eq("up-copy"), anyInt(), anyLong(), anyLong()))
                .willReturn("e");
        given(commit.commitDuplicate(any(), any(), any(), anyInt(), any())).willReturn(saved);

        writer.write(dto, USER);

        var order = inOrder(tx, storage);
        order.verify(tx).attachStorage(ID, KEY, "up-copy");
        order.verify(storage).uploadPartCopy("1/src", KEY, "up-copy", 1, 0, 512 * MIB - 1);
        order.verify(tx).touch(ID);
        order.verify(tx).markCompleting(ID, USER);
        order.verify(storage)
                .completeMultipartUpload(eq(KEY), eq("up-copy"), Mockito.argThat(parts -> parts.size() == 12));
        verify(storage, never()).copy(anyString(), anyString());
    }

    @Test
    @DisplayName("5GiB 이하 복사 — CopyObject 한 번(uploadId 없음)")
    void smallCopy() {
        var dto = FileUploadDto.builder()
                .userSeq(USER)
                .fileSize(40L)
                .contentType("text/plain")
                .originalFileName("a.txt")
                .resourceSaveType(ResourceSaveType.DUPLICATE)
                .contentSource(new FileContentSource.StorageCopy("1/src"))
                .build();
        given(storage.headContentLength("1/src")).willReturn(40L);
        given(storage.headContentLength(KEY)).willReturn(40L);
        given(commit.commitDuplicate(any(), any(), any(), anyInt(), any())).willReturn(saved);

        writer.write(dto, USER);

        verify(tx).attachStorage(ID, KEY, null);
        verify(storage).copy("1/src", KEY);
        verify(storage, never()).createMultipartUpload(anyString(), anyString());
        verify(inspector, never()).verify(anyString(), any(), anyLong()); // 복사는 이미 저장소에 있던 내용 — 매직바이트 검사 안 함
    }

    @Test
    @DisplayName("Content-Type 은 클라이언트 값을 버리고 서버가 확장자로(규칙 3), 모르면 application/octet-stream — 세션·스토리지·커밋에 같은 값")
    void contentTypeResolved() {
        assertThat(UploadSessionWriter.resolveContentType("report.pdf")).isEqualTo("application/pdf");
        assertThat(UploadSessionWriter.resolveContentType("Photo.JPG")).isEqualTo("image/jpeg");
        assertThat(UploadSessionWriter.resolveContentType("noext")).isEqualTo("application/octet-stream");
        assertThat(UploadSessionWriter.resolveContentType(" ")).isEqualTo("application/octet-stream");
        assertThat(UploadSessionWriter.resolveContentType(null)).isEqualTo("application/octet-stream");

        given(storage.headContentLength(KEY)).willReturn(10L);
        given(commit.commitDuplicate(any(), any(), any(), anyInt(), any())).willReturn(saved);
        // 클라이언트가 text/html 을 붙여 보내도 저장되는 값은 확장자(pdf) 기준
        var dto = streamDto(10).toBuilder()
                .contentType("text/html")
                .originalFileName("report.pdf")
                .build();

        writer.write(dto, USER);

        verify(tx).create(Mockito.argThat(q -> "application/pdf".equals(q.contentType())));
        verify(storage).putObject(eq(KEY), eq("application/pdf"), any(), eq(10L));
        verify(commit)
                .commitDuplicate(
                        eq(ID),
                        eq(KEY),
                        Mockito.argThat(d -> "application/pdf".equals(d.getContentType())),
                        eq(USER),
                        Mockito.isNull());
    }

    @Test
    @DisplayName("버전 저장 Content-Type 은 대상 파일 확장자로 — report.pdf 에 photo.png(image/png)를 올려도 application/pdf")
    void versionContentTypeFollowsTarget() {
        given(storage.headContentLength(KEY)).willReturn(10L);
        given(commit.commitVersion(any(), any(), any(), anyInt(), any())).willReturn(saved);
        given(locks.findFileExt(USER, 55L)).willReturn(Optional.of("pdf"));
        var dto = typed(
                        ResourceSaveType.VERSION,
                        new FileContentSource.Stream(
                                new FileData("image/png", new ByteArrayInputStream(new byte[10]), 10)),
                        10)
                .toBuilder()
                .contentType("image/png")
                .originalFileName("photo.png")
                .build();

        writer.write(dto, USER);

        verify(tx).create(Mockito.argThat(q -> "application/pdf".equals(q.contentType())));
        verify(commit)
                .commitVersion(
                        eq(ID),
                        eq(KEY),
                        Mockito.argThat(d -> "application/pdf".equals(d.getContentType())),
                        eq(USER),
                        Mockito.isNull());
    }

    @Test
    @DisplayName("uploadId 를 세션에 못 남기면 — 받은 uploadId 로 ABORT 를 직접 등록(failWithAbort), 일반 실패 처리는 하지 않는다")
    void attachFailureRegistersAbortDirectly() {
        given(storage.createMultipartUpload(eq(KEY), anyString())).willReturn("up-1");
        willThrow(new IllegalStateException("db down")).given(tx).attachStorage(ID, KEY, "up-1");

        assertThatThrownBy(() -> writer.write(streamDto(40 * MIB), USER)).hasMessage("db down");

        verify(tx).failWithAbort(eq(ID), eq(KEY), eq("up-1"), eq(UploadSessionFailReason.STORAGE_ERROR), anyString());
        verify(tx, never()).fail(any(), any(), any(), any(), any());
        verify(storage, never()).uploadPart(anyString(), anyString(), anyInt(), any(), anyLong());
    }

    @Test
    @DisplayName("단일 PUT 실패 — PENDING 에서 FAILED(STORAGE_ERROR), 조립 전 정리(단일 요청이면 DELETE)")
    void putFailure() {
        willThrow(StorageException.type(StorageErrorCode.UPLOAD_FAILED))
                .given(storage)
                .putObject(anyString(), anyString(), any(), anyLong());
        given(tx.fail(any(), any(), any(), any(), any())).willReturn(true);

        assertThatThrownBy(() -> writer.write(streamDto(10), USER)).isInstanceOf(StorageException.class);

        verify(tx)
                .fail(
                        eq(ID),
                        eq(UploadSessionStatus.PENDING),
                        eq(UploadSessionFailReason.STORAGE_ERROR),
                        anyString(),
                        eq(CleanupPhase.BEFORE_ASSEMBLE));
        verify(commit, never()).commitDuplicate(any(), any(), any(), anyInt(), any());
    }

    @Test
    @DisplayName("조립(complete) 실패 — 결과 불명확: COMPLETING 에서 FAILED, ABORT + DELETE")
    void completeFailureIsAmbiguous() {
        given(storage.createMultipartUpload(eq(KEY), anyString())).willReturn("up-1");
        given(storage.uploadPart(any(), any(), anyInt(), any(), anyLong())).willReturn("e");
        willThrow(StorageException.type(StorageErrorCode.MULTIPART_FAILED))
                .given(storage)
                .completeMultipartUpload(any(), any(), any());
        given(tx.fail(any(), any(), any(), any(), any())).willReturn(true);

        assertThatThrownBy(() -> writer.write(streamDto(40 * MIB), USER)).isInstanceOf(StorageException.class);

        verify(tx)
                .fail(
                        eq(ID),
                        eq(UploadSessionStatus.COMPLETING),
                        eq(UploadSessionFailReason.COMMIT_ERROR),
                        anyString(),
                        eq(CleanupPhase.AMBIGUOUS));
    }

    @Test
    @DisplayName("커밋 tx 의 일시적 DB 오류(교착 등)는 커밋만 재시도 — 스토리지는 다시 부르지 않는다")
    void commitRetriedOnTransientError() {
        given(storage.headContentLength(KEY)).willReturn(10L);
        given(commit.commitDuplicate(any(), any(), any(), anyInt(), any()))
                .willThrow(new CannotAcquireLockException("deadlock"))
                .willThrow(new CannotAcquireLockException("deadlock"))
                .willReturn(saved);

        assertThat(writer.write(streamDto(10), USER)).isSameAs(saved);

        verify(commit, times(3)).commitDuplicate(any(), any(), any(), anyInt(), any());
        verify(storage, times(1)).putObject(anyString(), anyString(), any(), anyLong());
        verify(tx, never()).fail(any(), any(), any(), any(), any());
    }

    @Test
    @DisplayName("커밋 재시도 소진 — COMPLETING 에서 FAILED, 조립 뒤 정리(DELETE)")
    void commitRetriesExhausted() {
        given(storage.headContentLength(KEY)).willReturn(10L);
        given(commit.commitDuplicate(any(), any(), any(), anyInt(), any()))
                .willThrow(new CannotAcquireLockException("deadlock"));
        given(tx.fail(any(), any(), any(), any(), any())).willReturn(true);

        assertThatThrownBy(() -> writer.write(streamDto(10), USER)).isInstanceOf(CannotAcquireLockException.class);

        verify(commit, times(UploadSessionWriter.COMMIT_ATTEMPTS))
                .commitDuplicate(any(), any(), any(), anyInt(), any());
        verify(tx)
                .fail(
                        eq(ID),
                        eq(UploadSessionStatus.COMPLETING),
                        eq(UploadSessionFailReason.COMMIT_ERROR),
                        anyString(),
                        eq(CleanupPhase.AFTER_ASSEMBLE));
    }

    @Test
    @DisplayName("커밋 뒤 예외(응답 유실) — FAILED 전환이 0행이고 세션이 COMPLETED 면 저장된 결과를 돌려준다(DB 상태가 정본)")
    void commitSucceededDespiteError() {
        given(storage.headContentLength(KEY)).willReturn(10L);
        given(commit.commitDuplicate(any(), any(), any(), anyInt(), any()))
                .willThrow(new IllegalStateException("connection reset after commit"));
        given(tx.fail(any(), any(), any(), any(), any())).willReturn(false);
        given(tx.find(ID, USER))
                .willReturn(Optional.of(new UploadSessionData(
                        ID,
                        TENANT,
                        USER,
                        USER,
                        UploadSaveType.DUPLICATE,
                        null,
                        null,
                        null,
                        null,
                        "a.docx",
                        "application/octet-stream",
                        10,
                        KEY,
                        null,
                        null,
                        null,
                        UploadSessionStatus.COMPLETED,
                        null,
                        100L,
                        "a (1).docx",
                        null,
                        null,
                        null)));

        ResourceSaveResult result = writer.write(streamDto(10), USER);

        assertThat(result.resourceSeq()).isEqualTo(100L);
        assertThat(result.resourceName()).isEqualTo("a (1).docx");
    }

    @Test
    @DisplayName("커밋 시 용량 초과 — FAILED(QUOTA_EXCEEDED) + DELETE, 용량 초과 알림, IS_FULL 전파")
    void commitQuotaExceeded() {
        given(storage.headContentLength(KEY)).willReturn(10L);
        given(commit.commitDuplicate(any(), any(), any(), anyInt(), any()))
                .willThrow(ApiRuntimeException.type(QuotaErrorCode.IS_FULL));
        given(tx.fail(any(), any(), any(), any(), any())).willReturn(true);

        assertThatThrownBy(() -> writer.write(streamDto(10), USER))
                .isInstanceOfSatisfying(
                        ApiRuntimeException.class, e -> assertThat(e.getCode()).isEqualTo(QuotaErrorCode.IS_FULL));

        verify(tx)
                .fail(
                        eq(ID),
                        eq(UploadSessionStatus.COMPLETING),
                        eq(UploadSessionFailReason.QUOTA_EXCEEDED),
                        anyString(),
                        eq(CleanupPhase.AFTER_ASSEMBLE));
        verify(quotaService).notifyQuotaExceeded(USER, USER);
    }

    @Test
    @DisplayName("매직바이트 검사 이름 — 신규는 업로드한 파일명, 버전 저장·덮어쓰기는 대상 파일의 확장자(이름·확장자는 대상 것이 유지되므로)")
    void inspectionUsesTargetExtension() {
        given(storage.headContentLength(KEY)).willReturn(10L);
        given(commit.commitDuplicate(any(), any(), any(), anyInt(), any())).willReturn(saved);
        given(commit.commitVersion(any(), any(), any(), anyInt(), any())).willReturn(saved);
        given(locks.findFileExt(USER, 55L)).willReturn(Optional.of("pdf"));

        writer.write(streamDto(10), USER);
        writer.write(
                typed(
                        ResourceSaveType.VERSION,
                        new FileContentSource.Stream(
                                new FileData("image/png", new ByteArrayInputStream(new byte[10]), 10)),
                        10),
                USER);

        verify(inspector).verify(eq(KEY), eq(streamDto(10).getOriginalFileName()), eq(10L));
        verify(inspector).verify(KEY, "target.pdf", 10L);
    }

    @Test
    @DisplayName("매직바이트 불일치 — 커밋하지 않고 FAILED(CONTENT_MISMATCH) + DELETE(조립 뒤), UPLOAD_CONTENT_MISMATCH 전파")
    void contentMismatch() {
        given(storage.headContentLength(KEY)).willReturn(10L);
        willThrow(ApiRuntimeException.type(UploadSessionErrorCode.UPLOAD_CONTENT_MISMATCH))
                .given(inspector)
                .verify(eq(KEY), any(), eq(10L));
        given(tx.fail(any(), any(), any(), any(), any())).willReturn(true);

        assertThatThrownBy(() -> writer.write(streamDto(10), USER))
                .isInstanceOfSatisfying(
                        ApiRuntimeException.class,
                        e -> assertThat(e.getCode()).isEqualTo(UploadSessionErrorCode.UPLOAD_CONTENT_MISMATCH));

        verify(commit, never()).commitDuplicate(any(), any(), any(), anyInt(), any());
        verify(tx)
                .fail(
                        eq(ID),
                        eq(UploadSessionStatus.COMPLETING),
                        eq(UploadSessionFailReason.CONTENT_MISMATCH),
                        anyString(),
                        eq(CleanupPhase.AFTER_ASSEMBLE));
    }

    @Test
    @DisplayName("커밋 tx 권한 재확인 실패 — FAILED(PERMISSION_DENIED) + DELETE(조립 뒤), ACCESS_DENIED 전파, 용량 알림 없음")
    void commitPermissionDenied() {
        given(storage.headContentLength(KEY)).willReturn(10L);
        given(commit.commitDuplicate(any(), any(), any(), anyInt(), any()))
                .willThrow(ApiRuntimeException.type(
                        com.stowbase.drive.permission.enums.PermissionErrorCode.ACCESS_DENIED));
        given(tx.fail(any(), any(), any(), any(), any())).willReturn(true);

        assertThatThrownBy(() -> writer.write(streamDto(10), USER))
                .isInstanceOfSatisfying(
                        ApiRuntimeException.class,
                        e -> assertThat(e.getCode())
                                .isEqualTo(com.stowbase.drive.permission.enums.PermissionErrorCode.ACCESS_DENIED));

        verify(tx)
                .fail(
                        eq(ID),
                        eq(UploadSessionStatus.COMPLETING),
                        eq(UploadSessionFailReason.PERMISSION_DENIED),
                        anyString(),
                        eq(CleanupPhase.AFTER_ASSEMBLE));
        verify(quotaService, never()).notifyQuotaExceeded(anyInt(), anyInt());
    }

    @Test
    @DisplayName("실패 기록조차 실패 — 원래 예외를 던지고(실패 기록 예외는 suppressed) 세션은 스케줄러가 정리")
    void failRecordingFailure() {
        willThrow(StorageException.type(StorageErrorCode.UPLOAD_FAILED))
                .given(storage)
                .putObject(anyString(), anyString(), any(), anyLong());
        given(tx.fail(any(), any(), any(), any(), any())).willThrow(new IllegalStateException("db down"));

        assertThatThrownBy(() -> writer.write(streamDto(10), USER))
                .isInstanceOf(StorageException.class)
                .satisfies(e -> assertThat(e.getSuppressed()).hasSize(1));
    }

    @Test
    @DisplayName("스트림 길이가 신고 크기와 다르면 스토리지를 부르지 않고 VALIDATION 으로 끝낸다")
    void declaredSizeMismatch() {
        var dto = streamDto(10).toBuilder()
                .contentSource(new FileContentSource.Stream(
                        new FileData("text/plain", new ByteArrayInputStream(new byte[3]), 3)))
                .build();
        given(tx.fail(any(), any(), any(), any(), any())).willReturn(true);

        assertThatThrownBy(() -> writer.write(dto, USER)).isInstanceOf(ApiRuntimeException.class);

        verify(storage, never()).putObject(anyString(), anyString(), any(), anyLong());
        verify(tx)
                .fail(
                        eq(ID),
                        eq(UploadSessionStatus.PENDING),
                        eq(UploadSessionFailReason.VALIDATION),
                        anyString(),
                        eq(CleanupPhase.BEFORE_ASSEMBLE));
    }

    // ------------------------------------------------------------------ 저장 유형별 세션·커밋

    private static FileUploadDto typed(ResourceSaveType type, FileContentSource source, long size) {
        return FileUploadDto.builder()
                .userSeq(USER)
                .resourceSeq(55L)
                .fileSize(size)
                .contentType("text/plain")
                .originalFileName("a.txt")
                .resourceSaveType(type)
                .contentSource(source)
                .build();
    }

    @Test
    @DisplayName("OVERWRITE — 세션 시작 시 대상의 현재 key 를 base key 로 남기고, 커밋은 그 key 로 낙관적 비교")
    void overwriteRecordsBaseKey() {
        given(locks.findFileBase(USER, 55L))
                .willReturn(Optional.of(
                        new com.stowbase.drive.upload.session.repository.UploadLockRepository.FileBase("3/base", 4L)));
        given(storage.headContentLength(KEY)).willReturn(10L);
        given(commit.commitOverwrite(any(), any(), any(), any(), anyInt(), any()))
                .willReturn(saved);

        writer.write(
                typed(
                        ResourceSaveType.OVERWRITE,
                        new FileContentSource.Stream(
                                new FileData("text/plain", new ByteArrayInputStream(new byte[10]), 10)),
                        10),
                USER);

        verify(tx)
                .create(Mockito.argThat(q -> q.saveType() == UploadSaveType.OVERWRITE
                        && "3/base".equals(q.baseStorageKey())
                        && q.resourceSeq() == 55L
                        && q.reserveByte() == 6L)); // 진행 중 용량 = 새 10 − 기존 4
        verify(commit).commitOverwrite(eq(ID), eq(KEY), eq("3/base"), any(), eq(USER), Mockito.isNull());
    }

    @Test
    @DisplayName("OVERWRITE 대상이 없으면(삭제·휴지통) 세션을 만들지 않고 NOT_FOUND")
    void overwriteTargetMissing() {
        given(locks.findFileBase(USER, 55L)).willReturn(Optional.empty());

        assertThatThrownBy(() -> writer.write(
                        typed(
                                ResourceSaveType.OVERWRITE,
                                new FileContentSource.Stream(
                                        new FileData("text/plain", new ByteArrayInputStream(new byte[10]), 10)),
                                10),
                        USER))
                .isInstanceOfSatisfying(
                        ApiRuntimeException.class,
                        e -> assertThat(e.getCode())
                                .isEqualTo(com.stowbase.drive.resource.exception.ResourceErrorCode.NOT_FOUND));
        verify(tx, never()).create(any());
    }

    @Test
    @DisplayName("대상(부모 폴더·대상 파일)이 그 드라이브에 없으면 세션·스토리지를 만들기 전에 NOT_FOUND — 소유자 기준으로 본다")
    void targetMissingRejectedBeforeSession() {
        var dto = streamDto(10).toBuilder().parentFolderSeq(77L).build();
        given(locks.isTargetLive(USER, UploadSaveType.DUPLICATE, 77L, null)).willReturn(false);

        assertThatThrownBy(() -> writer.write(dto, USER))
                .isInstanceOfSatisfying(
                        ApiRuntimeException.class,
                        e -> assertThat(e.getCode())
                                .isEqualTo(com.stowbase.drive.resource.exception.ResourceErrorCode.NOT_FOUND));
        verify(tx, never()).create(any());
        Mockito.verifyNoInteractions(storage, quotaService);
    }

    @Test
    @DisplayName("VERSION(내용) → 세션 VERSION, 스토리지 객체가 출처인 VERSION(버전 복원) → 세션 RESTORE — 커밋은 둘 다 commitVersion")
    void versionAndRestoreUseVersionCommit() {
        given(storage.headContentLength(any())).willReturn(10L);
        given(commit.commitVersion(any(), any(), any(), anyInt(), any())).willReturn(saved);

        writer.write(
                typed(
                        ResourceSaveType.VERSION,
                        new FileContentSource.Stream(
                                new FileData("text/plain", new ByteArrayInputStream(new byte[10]), 10)),
                        10),
                USER);
        writer.write(typed(ResourceSaveType.VERSION, new FileContentSource.StorageCopy("1/v1"), 10), USER);

        verify(tx).create(Mockito.argThat(q -> q != null && q.saveType() == UploadSaveType.VERSION));
        verify(tx).create(Mockito.argThat(q -> q != null && q.saveType() == UploadSaveType.RESTORE));
        verify(commit, times(2)).commitVersion(eq(ID), eq(KEY), any(), eq(USER), Mockito.isNull());
        verify(storage).copy("1/v1", KEY);
    }
}
