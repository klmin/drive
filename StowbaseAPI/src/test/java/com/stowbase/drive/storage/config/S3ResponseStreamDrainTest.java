package com.stowbase.drive.storage.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.stowbase.drive.storage.properties.S3HttpClientProperty;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.ResponseInputStream;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;

/**
 * 다운로드 도중 끊을 때 S3 응답 스트림을 {@code close()} 만 하면 남은 본문을 끝까지 읽는지(drain) — 운영과 같은 Apache 클라이언트 설정으로 잰다.
 *
 * <p>S3 대신 본문을 보낸 만큼 세는 로컬 HTTP 서버를 쓴다(Docker 없이 돈다). 클라이언트가 1MB 만 읽고 멈춘 뒤
 * 서버가 실제로 보낸 바이트로 판단한다 — TCP 버퍼(수 MB)만큼은 끊은 뒤에도 더 나갈 수 있어 본문을 넉넉히(64MB) 잡았다.
 */
@DisplayName("S3 응답 스트림 — close 는 남은 본문을 끝까지 읽고, abort 는 바로 끊는다")
class S3ResponseStreamDrainTest {

    private static final long OBJECT_SIZE = 64L * 1024 * 1024;
    private static final int READ_BEFORE_STOP = 1024 * 1024;
    private static final int CHUNK = 64 * 1024;

    private HttpServer server;
    private S3Client s3;
    private final AtomicLong sent = new AtomicLong();
    private final CountDownLatch responseEnded = new CountDownLatch(1);

    @BeforeEach
    void setUp() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            exchange.getResponseHeaders().add("Content-Type", "application/octet-stream");
            exchange.sendResponseHeaders(200, OBJECT_SIZE);
            byte[] chunk = new byte[CHUNK];
            try (OutputStream body = exchange.getResponseBody()) {
                for (long written = 0; written < OBJECT_SIZE; written += CHUNK) {
                    body.write(chunk);
                    sent.addAndGet(CHUNK);
                }
            } catch (IOException clientGone) {
                // abort 로 연결이 끊기면 여기로 온다
            } finally {
                responseEnded.countDown();
            }
        });
        server.start();

        var http =
                new S3HttpClientProperty(4, Duration.ofSeconds(2), Duration.ofSeconds(2), Duration.ofSeconds(30), true);
        s3 = S3Client.builder()
                .httpClientBuilder(S3ClientConfig.apacheHttpClient(http))
                .region(Region.US_EAST_1)
                .credentialsProvider(StaticCredentialsProvider.create(AwsBasicCredentials.create("test", "test")))
                .endpointOverride(
                        URI.create("http://127.0.0.1:" + server.getAddress().getPort()))
                .serviceConfiguration(
                        S3Configuration.builder().pathStyleAccessEnabled(true).build())
                .build();
    }

    @AfterEach
    void tearDown() {
        s3.close();
        server.stop(0);
    }

    @Test
    @DisplayName("close 만 하면 읽지 않은 본문까지 스토리지에서 다 받는다")
    void closeDrainsRemainingBody() throws Exception {
        ResponseInputStream<GetObjectResponse> in = openAndReadPart();

        in.close();

        assertThat(responseEnded.await(30, TimeUnit.SECONDS)).isTrue();
        assertThat(sent.get()).as("끊은 뒤에도 남은 본문을 끝까지 보냈다").isEqualTo(OBJECT_SIZE);
    }

    @Test
    @DisplayName("abort 하고 close 하면 남은 본문을 받지 않고 끊는다")
    void abortBeforeCloseStopsTransfer() throws Exception {
        ResponseInputStream<GetObjectResponse> in = openAndReadPart();

        in.abort();
        in.close();

        assertThat(responseEnded.await(30, TimeUnit.SECONDS)).isTrue();
        assertThat(sent.get()).as("읽은 1MB + TCP 버퍼 정도에서 멈춘다").isLessThan(OBJECT_SIZE / 2);
    }

    @Test
    @DisplayName("close 뒤 abort 는 늦다 — try-with-resources 의 catch 에서 abort 하면 이미 다 읽은 뒤다")
    void abortAfterCloseIsTooLate() throws Exception {
        ResponseInputStream<GetObjectResponse> in = openAndReadPart();

        in.close();
        in.abort();

        assertThat(responseEnded.await(30, TimeUnit.SECONDS)).isTrue();
        assertThat(sent.get()).isEqualTo(OBJECT_SIZE);
    }

    private ResponseInputStream<GetObjectResponse> openAndReadPart() throws IOException {
        ResponseInputStream<GetObjectResponse> in =
                s3.getObject(r -> r.bucket("stowbase").key("big.bin"));
        assertThat(in.response().contentLength()).as("본문을 읽기 전에 길이를 안다").isEqualTo(OBJECT_SIZE);
        assertThat(in.readNBytes(READ_BEFORE_STOP)).hasSize(READ_BEFORE_STOP);
        return in;
    }
}
