package com.stowbase.drive.storage.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.stowbase.common.TestS3Container;
import com.stowbase.common.file.model.AbortableContent;
import com.stowbase.common.file.model.FileData;
import com.stowbase.common.file.model.FileRange;
import com.stowbase.common.file.model.FileRange.OnMismatch;
import com.stowbase.drive.storage.exception.RangeNotSatisfiableException;
import com.stowbase.drive.storage.exception.StorageErrorCode;
import com.stowbase.drive.storage.exception.StorageException;
import com.stowbase.drive.storage.properties.S3ConnectionProperty;
import com.stowbase.drive.storage.properties.StorageProperty;
import com.stowbase.drive.storage.result.StoragePart;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.net.URI;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mockito;
import org.testcontainers.containers.GenericContainer;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3AsyncClient;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;

/**
 * 스토리지 계약 테스트(docs/design/upload-session-redesign.md 단계 1) — 업로드 세션이 기대는 S3 동작을 실제 S3 호환 스토리지(MinIO)로 확인한다:
 * create·part·list·complete·abort(멱등)·range·copy·uploadPartCopy, NoSuchUpload 매핑, 같은 번호 재업로드 덮어쓰기.
 * Ceph·RustFS 는 같은 테스트를 이미지만 바꿔 돌린다(미결: 단계 1 결과로 확정).
 */
@DisplayName("S3StorageService 멀티파트 계약(MinIO)")
class S3StorageServiceMultipartContractTest {

    private static final String ACCESS_KEY = "mp-test-access";
    private static final String SECRET_KEY = "mp-test-secret-key";
    private static final String BUCKET = "mp-test-bucket";
    private static final int MIB = 1024 * 1024;
    /** S3 비마지막 파트 최소 크기 */
    private static final int PART = 5 * MIB;

    @SuppressWarnings("resource")
    private static final GenericContainer<?> MINIO = TestS3Container.create(ACCESS_KEY, SECRET_KEY);

    private static S3Client s3Client;
    private static S3StorageService storage;

    @BeforeAll
    static void start() {
        MINIO.start();
        String endpoint = "http://" + MINIO.getHost() + ":" + MINIO.getMappedPort(9000);
        s3Client = S3Client.builder()
                .endpointOverride(URI.create(endpoint))
                .region(Region.US_EAST_1)
                .credentialsProvider(
                        StaticCredentialsProvider.create(AwsBasicCredentials.create(ACCESS_KEY, SECRET_KEY)))
                .serviceConfiguration(
                        S3Configuration.builder().pathStyleAccessEnabled(true).build())
                .build();
        s3Client.createBucket(b -> b.bucket(BUCKET));
        storage = new S3StorageService(
                s3Client,
                Mockito.mock(S3AsyncClient.class),
                new S3ConnectionProperty(endpoint, "us-east-1", ACCESS_KEY, SECRET_KEY, BUCKET),
                Mockito.mock(StorageProperty.class));
    }

    @AfterAll
    static void stop() {
        if (s3Client != null) {
            s3Client.close();
        }
        MINIO.stop();
    }

    private static String newKey() {
        return "1/" + UUID.randomUUID();
    }

    private static byte[] randomBytes(int size, long seed) {
        byte[] bytes = new byte[size];
        new Random(seed).nextBytes(bytes);
        return bytes;
    }

    private static byte[] readAll(String key) throws Exception {
        try (InputStream in = storage.getFileData(key).content()) {
            return in.readAllBytes();
        }
    }

    @Test
    @DisplayName("create → 파트 병렬·역순 업로드 → listParts(번호순·크기) → complete → 내용·크기·Content-Type 일치")
    void fullCycle() throws Exception {
        String key = newKey();
        byte[] data = randomBytes(PART * 2 + 123, 1);
        String uploadId = storage.createMultipartUpload(key, "application/pdf");

        // 순서 무관 — 마지막 파트부터 올린다
        storage.uploadPart(key, uploadId, 3, new ByteArrayInputStream(data, PART * 2, 123), 123);
        storage.uploadPart(key, uploadId, 1, new ByteArrayInputStream(data, 0, PART), PART);
        storage.uploadPart(key, uploadId, 2, new ByteArrayInputStream(data, PART, PART), PART);

        List<StoragePart> parts = storage.listParts(key, uploadId);
        assertThat(parts).extracting(StoragePart::partNumber).containsExactly(1, 2, 3);
        assertThat(parts).extracting(StoragePart::size).containsExactly((long) PART, (long) PART, 123L);

        storage.completeMultipartUpload(key, uploadId, parts);

        assertThat(storage.headContentLength(key)).isEqualTo(data.length);
        assertThat(storage.getFileMetadata(key).contentType()).isEqualTo("application/pdf");
        assertThat(readAll(key)).isEqualTo(data);
    }

    @Test
    @DisplayName("같은 번호 재업로드는 덮어쓴다(마지막 것이 남는다)")
    void reuploadOverwritesPart() throws Exception {
        String key = newKey();
        String uploadId = storage.createMultipartUpload(key, "text/plain");
        storage.uploadPart(key, uploadId, 1, new ByteArrayInputStream("first".getBytes()), 5);
        storage.uploadPart(key, uploadId, 1, new ByteArrayInputStream("second".getBytes()), 6);

        List<StoragePart> parts = storage.listParts(key, uploadId);
        assertThat(parts).singleElement().satisfies(p -> assertThat(p.size()).isEqualTo(6));

        storage.completeMultipartUpload(key, uploadId, parts);
        assertThat(new String(readAll(key))).isEqualTo("second");
    }

    @Test
    @DisplayName("uploadPart 는 length 만큼만 읽고 원본 스트림을 닫지 않는다 — 한 스트림을 파트별로 잘라 쓸 수 있다")
    void uploadPartReadsOnlyItsLength() throws Exception {
        String key = newKey();
        byte[] data = randomBytes(PART * 2 + 7, 2);
        String uploadId = storage.createMultipartUpload(key, "application/octet-stream");

        InputStream in = new ByteArrayInputStream(data);
        // 운영 경로(UploadSessionWriter)처럼 uploadPart 가 돌려준 ETag 로 조립한다
        List<StoragePart> parts = List.of(
                new StoragePart(1, storage.uploadPart(key, uploadId, 1, in, PART), PART),
                new StoragePart(2, storage.uploadPart(key, uploadId, 2, in, PART), PART),
                new StoragePart(3, storage.uploadPart(key, uploadId, 3, in, 7), 7));
        assertThat(storage.listParts(key, uploadId))
                .extracting(StoragePart::size)
                .containsExactly((long) PART, (long) PART, 7L);

        storage.completeMultipartUpload(key, uploadId, parts);
        assertThat(readAll(key)).isEqualTo(data);
    }

    @Test
    @DisplayName("abort 뒤 listParts·uploadPart 는 NO_SUCH_UPLOAD, abort 재호출은 성공(멱등)")
    void abortIsIdempotentAndMapsNoSuchUpload() {
        String key = newKey();
        String uploadId = storage.createMultipartUpload(key, "text/plain");
        storage.uploadPart(key, uploadId, 1, new ByteArrayInputStream("x".getBytes()), 1);

        storage.abortMultipartUpload(key, uploadId);
        assertThatCode(() -> storage.abortMultipartUpload(key, uploadId)).doesNotThrowAnyException();

        assertThatThrownBy(() -> storage.listParts(key, uploadId))
                .isInstanceOfSatisfying(
                        StorageException.class,
                        e -> assertThat(e.getCode()).isEqualTo(StorageErrorCode.NO_SUCH_UPLOAD));
        assertThatThrownBy(() -> storage.uploadPart(key, uploadId, 2, new ByteArrayInputStream("y".getBytes()), 1))
                .isInstanceOfSatisfying(
                        StorageException.class,
                        e -> assertThat(e.getCode()).isEqualTo(StorageErrorCode.NO_SUCH_UPLOAD));
    }

    @Test
    @DisplayName("없는 uploadId 의 abort 도 성공(멱등)")
    void abortUnknownUpload() {
        assertThatCode(() -> storage.abortMultipartUpload(newKey(), "does-not-exist"))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("putObject — 0바이트·작은 파일 단일 PUT")
    void putObjectSingle() throws Exception {
        String empty = newKey();
        storage.putObject(empty, "text/plain", new ByteArrayInputStream(new byte[0]), 0);
        assertThat(storage.headContentLength(empty)).isZero();

        String small = newKey();
        storage.putObject(small, "text/plain", new ByteArrayInputStream("hello".getBytes()), 5);
        assertThat(new String(readAll(small))).isEqualTo("hello");
    }

    @Test
    @DisplayName("readRange — 앞부분만, 객체보다 긴 범위는 있는 만큼, 0바이트 객체는 빈 배열")
    void readRange() {
        String key = newKey();
        byte[] data = randomBytes(1000, 3);
        storage.putObject(key, "application/octet-stream", new ByteArrayInputStream(data), data.length);

        assertThat(storage.readRange(key, 0, 99)).isEqualTo(Arrays.copyOfRange(data, 0, 100));
        assertThat(storage.readRange(key, 0, 65_535)).isEqualTo(data);

        String empty = newKey();
        storage.putObject(empty, "text/plain", new ByteArrayInputStream(new byte[0]), 0);
        assertThat(storage.readRange(empty, 0, 65_535)).isEmpty();
    }

    @Test
    @DisplayName("headContentLength — 없는 객체는 NO_SUCH_KEY")
    void headMissing() {
        assertThatThrownBy(() -> storage.headContentLength(newKey()))
                .isInstanceOfSatisfying(
                        StorageException.class, e -> assertThat(e.getCode()).isEqualTo(StorageErrorCode.NO_SUCH_KEY));
    }

    @Test
    @DisplayName("버킷 lifecycle — MinIO 는 AbortIncompleteMultipartUpload 를 지원하지 않는다(400): 기동은 계속하고 기존 규칙은 건드리지 않는다")
    void bucketLifecycleRule() {
        s3Client.putBucketLifecycleConfiguration(req -> req.bucket(BUCKET)
                .lifecycleConfiguration(c -> c.rules(software.amazon.awssdk.services.s3.model.LifecycleRule.builder()
                        .id("ops-rule")
                        .status(software.amazon.awssdk.services.s3.model.ExpirationStatus.ENABLED)
                        .filter(f -> f.prefix("tmp/"))
                        .expiration(e -> e.days(30))
                        .build())));
        var property = new com.stowbase.drive.upload.session.properties.UploadSessionProperty(
                Duration.ofHours(1),
                Duration.ofMinutes(30),
                Duration.ofDays(7),
                Duration.ofHours(24),
                org.springframework.util.unit.DataSize.ofMegabytes(16),
                org.springframework.util.unit.DataSize.ofMegabytes(32),
                org.springframework.util.unit.DataSize.ofTerabytes(5),
                4,
                50,
                500,
                true,
                1);
        var initializer = new com.stowbase.drive.storage.config.S3BucketInitializer(
                s3Client,
                new S3ConnectionProperty("http://unused", "us-east-1", ACCESS_KEY, SECRET_KEY, BUCKET),
                Mockito.mock(StorageProperty.class),
                property);

        assertThatCode(initializer::init).doesNotThrowAnyException();

        // MinIO 는 미완성 업로드를 자체 정리(stale_uploads_expiry, 기본 24h)하고 lifecycle 의 이 동작은 거부한다 — Ceph·AWS 에서는 규칙이 들어간다(병합 로직은
        // S3BucketInitializerTest)
        var rules = s3Client.getBucketLifecycleConfiguration(req -> req.bucket(BUCKET))
                .rules();
        assertThat(rules)
                .extracting(software.amazon.awssdk.services.s3.model.LifecycleRule::id)
                .contains("ops-rule");
    }

    @Test
    @DisplayName("서버측 복사 — copy(CopyObject)와 uploadPartCopy(범위별 조립) 모두 같은 내용·Content-Type")
    void serverSideCopy() throws Exception {
        String source = newKey();
        byte[] data = randomBytes(PART + 11, 4);
        storage.putObject(source, "image/png", new ByteArrayInputStream(data), data.length);

        String single = newKey();
        storage.copy(source, single);
        assertThat(readAll(single)).isEqualTo(data);
        assertThat(storage.getFileMetadata(single).contentType()).isEqualTo("image/png");

        String multipart = newKey();
        String uploadId = storage.createMultipartUpload(multipart, "image/png");
        String first = storage.uploadPartCopy(source, multipart, uploadId, 1, 0, PART - 1);
        String second = storage.uploadPartCopy(source, multipart, uploadId, 2, PART, data.length - 1);
        storage.completeMultipartUpload(
                multipart, uploadId, List.of(new StoragePart(1, first, PART), new StoragePart(2, second, 11)));
        assertThat(readAll(multipart)).isEqualTo(data);
        assertThat(storage.getFileMetadata(multipart).contentType()).isEqualTo("image/png");
    }

    @Test
    @DisplayName("이어받기 — 구간만 열고 Content-Range·ETag 를 돌려준다. ETag 가 같으면 이어서 연다")
    void openRange() throws Exception {
        String key = newKey();
        byte[] data = randomBytes(1000, 11);
        put(key, data);
        String etag = open(key, null, data);

        assertThat(etag).startsWith("\"").endsWith("\"");
        assertPartial(key, FileRange.of("bytes=100-199"), "bytes 100-199/1000", Arrays.copyOfRange(data, 100, 200));
        assertPartial(key, FileRange.of("bytes=-50"), "bytes 950-999/1000", Arrays.copyOfRange(data, 950, 1000));
        assertPartial(
                key,
                new FileRange("bytes=900-", etag, OnMismatch.SEND_FULL),
                "bytes 900-999/1000",
                Arrays.copyOfRange(data, 900, 1000));
        assertPartial(
                key,
                new FileRange("bytes=900-", etag, OnMismatch.REJECT),
                "bytes 900-999/1000",
                Arrays.copyOfRange(data, 900, 1000));
    }

    @ParameterizedTest
    @ValueSource(ints = {1000, 100})
    @DisplayName("이어받기 — 그 사이 내용이 바뀌면(구간이 새 파일 밖이어도) If-Range 는 새 내용 전체, If-Match 는 CONTENT_CHANGED")
    void openRangeAfterChange(int size) throws Exception {
        String key = newKey();
        byte[] before = randomBytes(1000, 12);
        put(key, before);
        String oldEtag = open(key, null, before);
        byte[] after = randomBytes(size, 13);
        put(key, after);

        String newEtag = open(key, new FileRange("bytes=900-", oldEtag, OnMismatch.SEND_FULL), after);

        assertThat(newEtag).isNotEqualTo(oldEtag);
        assertThatThrownBy(() -> storage.getFileData(key, new FileRange("bytes=900-", oldEtag, OnMismatch.REJECT)))
                .isInstanceOfSatisfying(
                        StorageException.class,
                        e -> assertThat(e.getCode()).isEqualTo(StorageErrorCode.CONTENT_CHANGED));
    }

    @Test
    @DisplayName("이어받기 — 구간이 파일 밖이면 실제 크기를 담은 416, 빈 파일은 빈 본문 전체")
    void openRangeOutside() throws Exception {
        String key = newKey();
        put(key, randomBytes(1000, 14));
        assertThatThrownBy(() -> storage.getFileData(key, FileRange.of("bytes=1000-")))
                .isInstanceOfSatisfying(
                        RangeNotSatisfiableException.class,
                        e -> assertThat(e.getSize()).isEqualTo(1000));

        String empty = newKey();
        put(empty, new byte[0]);
        open(empty, FileRange.of("bytes=0-"), new byte[0]);

        assertThatThrownBy(() -> storage.getFileData(newKey(), FileRange.of("bytes=0-")))
                .isInstanceOfSatisfying(
                        StorageException.class, e -> assertThat(e.getCode()).isEqualTo(StorageErrorCode.NO_SUCH_KEY));
    }

    private static void put(String key, byte[] data) {
        storage.putObject(key, "application/pdf", new ByteArrayInputStream(data), data.length);
    }

    /** 전체가 열렸는지 확인하고 ETag 를 돌려준다 */
    private static String open(String key, FileRange range, byte[] expected) throws Exception {
        FileData file = storage.getFileData(key, range);
        try (InputStream in = file.content()) {
            assertThat(in).isInstanceOf(AbortableContent.class); // 보내다 끊기면 남은 본문을 읽지 않고 끊는다
            assertThat(file.isPartial()).isFalse();
            assertThat(file.contentLength()).isEqualTo(expected.length);
            assertThat(in.readAllBytes()).isEqualTo(expected);
        }
        return file.etag();
    }

    private static void assertPartial(String key, FileRange range, String contentRange, byte[] expected)
            throws Exception {
        FileData file = storage.getFileData(key, range);
        try (InputStream in = file.content()) {
            assertThat(in).isInstanceOf(AbortableContent.class); // 보내다 끊기면 남은 본문을 읽지 않고 끊는다
            assertThat(file.contentRange()).isEqualTo(contentRange);
            assertThat(file.contentLength()).isEqualTo(expected.length);
            assertThat(in.readAllBytes()).isEqualTo(expected);
        }
    }
}
