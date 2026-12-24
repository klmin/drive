package com.stowbase.drive.storage.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.stowbase.drive.storage.config.S3ClientConfig;
import com.stowbase.drive.storage.enums.StorageType;
import com.stowbase.drive.storage.properties.S3ConnectionProperty;
import com.stowbase.drive.storage.properties.S3HttpClientProperty;
import com.stowbase.drive.storage.properties.StorageProperty;
import com.stowbase.drive.storage.util.ReopenableInputStream;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mockito;
import org.springframework.beans.factory.ObjectProvider;
import software.amazon.awssdk.services.s3.S3AsyncClient;
import software.amazon.awssdk.services.s3.S3Client;

/**
 * 스토리지가 첫 시도에 응답하지 않을 때(소켓 타임아웃) SDK 재시도가 본문을 처음부터 다시 보내는지 본다.
 * <p>
 * 부하 시작 직후 RustFS 가 일부 PUT 에 응답하지 않아 socket-timeout(30s) 뒤 재시도했는데, 본문 스트림을 되감지 못해
 * "The request content has fewer bytes than the specified content-length" 로 업로드가 500 이 나던 문제의 회귀 테스트.
 * 서버는 블로킹 소켓으로 직접 만든다(JDK HttpServer 는 일부 Windows 환경에서 루프백 파이프를 못 만든다).
 */
@DisplayName("S3 PUT 재시도 — 첫 시도가 타임아웃이면 본문을 처음부터 다시 보낸다")
class S3StorageServiceRetryBodyTest {

    private static final String BUCKET = "retry-test";
    private static final int SIZE = 100 * 1024;

    @TempDir
    Path tempDir;

    private ServerSocket server;
    private final AtomicInteger putHits = new AtomicInteger();
    private final List<byte[]> received = Collections.synchronizedList(new ArrayList<>());
    private S3Client s3Client;
    private S3StorageService storage;
    private byte[] content;

    @BeforeEach
    void setUp() throws Exception {
        server = new ServerSocket(0, 50, InetAddress.getLoopbackAddress());
        Thread acceptor = new Thread(this::acceptLoop, "retry-test-server");
        acceptor.setDaemon(true);
        acceptor.start();

        S3ConnectionProperty connection =
                new S3ConnectionProperty("http://127.0.0.1:" + server.getLocalPort(), null, "access", "secret", BUCKET);
        S3HttpClientProperty http =
                new S3HttpClientProperty(4, Duration.ofSeconds(2), Duration.ofSeconds(2), Duration.ofMillis(800), true);
        S3ClientConfig config = new S3ClientConfig(new StorageProperty(StorageType.RUSTFS), connection, http);
        s3Client = config.s3Client(config.s3CredentialsProvider(), provider(), provider());
        storage = new S3StorageService(
                s3Client, Mockito.mock(S3AsyncClient.class), connection, new StorageProperty(StorageType.RUSTFS));

        content = new byte[SIZE];
        new Random(42).nextBytes(content);
    }

    @AfterEach
    void tearDown() throws IOException {
        if (s3Client != null) {
            s3Client.close();
        }
        if (server != null) {
            server.close();
        }
    }

    @Test
    @DisplayName("디스크 임시 파일(Tomcat 이 큰 multipart 를 두는 곳) 스트림 — 재시도로 성공하고 서버가 받은 본문이 원본과 같다")
    void putObjectRetriesFromFileStream() throws Exception {
        Path file = tempDir.resolve("upload.bin");
        Files.write(file, content);
        try (InputStream in = Files.newInputStream(file)) {
            storage.putObject("1/obj", "application/octet-stream", in, SIZE);
        }
        assertRetriedWithFullBody();
    }

    @Test
    @DisplayName("메모리 스트림 — 재시도로 성공하고 서버가 받은 본문이 원본과 같다")
    void putObjectRetriesFromMemoryStream() {
        storage.putObject("1/obj", "application/octet-stream", new ByteArrayInputStream(content), SIZE);
        assertRetriedWithFullBody();
    }

    @Test
    @DisplayName("멀티파트 파트 — 재시도로 성공하고, 원본 스트림은 파트 길이만큼만 읽혀 다음 파트 위치에 있다")
    void uploadPartRetriesAndKeepsStreamPosition() throws Exception {
        byte[] twoParts = new byte[SIZE * 2];
        new Random(7).nextBytes(twoParts);
        InputStream in = new ByteArrayInputStream(twoParts);

        String eTag = storage.uploadPart("1/obj", "upload-1", 1, in, SIZE);

        assertThat(eTag).isNotBlank();
        assertThat(putHits).hasValue(2);
        assertThat(received.get(received.size() - 1)).isEqualTo(java.util.Arrays.copyOfRange(twoParts, 0, SIZE));
        // 다음 파트는 정확히 SIZE 위치부터 — 재시도용으로 더 읽거나 덜 읽으면 파트 경계가 어긋난다
        assertThat(in.readAllBytes()).isEqualTo(java.util.Arrays.copyOfRange(twoParts, SIZE, SIZE * 2));
    }

    @Test
    @DisplayName("다시 여는 업로드 파일(128KiB 초과) — 파트마다 파일을 다시 열어 되감고, 두 파트 모두 원본과 같다")
    void largePartsRetryByReopeningFile() throws Exception {
        int part = 512 * 1024;
        byte[] data = new byte[part * 2];
        new Random(11).nextBytes(data);
        Path file = tempDir.resolve("large.bin");
        Files.write(file, data);

        try (InputStream in = new ReopenableInputStream(() -> Files.newInputStream(file))) {
            storage.uploadPart("1/obj", "upload-1", 1, in, part); // 첫 PUT 은 타임아웃 → 재시도
            storage.uploadPart("1/obj", "upload-1", 2, in, part);
        }

        assertThat(putHits).hasValue(3);
        assertThat(received).hasSize(2);
        assertThat(received.get(0)).isEqualTo(java.util.Arrays.copyOfRange(data, 0, part));
        assertThat(received.get(1)).isEqualTo(java.util.Arrays.copyOfRange(data, part, part * 2));
    }

    private void assertRetriedWithFullBody() {
        assertThat(putHits).as("첫 시도 타임아웃 + 재시도 1번").hasValue(2);
        assertThat(received).hasSize(1);
        assertThat(received.get(0)).isEqualTo(content);
    }

    /** 첫 PUT 은 본문을 읽지 않고 응답도 하지 않는다(소켓 타임아웃 유도). 그다음부터는 본문을 다 읽고 200 */
    private void acceptLoop() {
        while (!server.isClosed()) {
            try {
                Socket socket = server.accept();
                Thread handler = new Thread(() -> serve(socket), "retry-test-conn");
                handler.setDaemon(true);
                handler.start();
            } catch (IOException e) {
                return;
            }
        }
    }

    private void serve(Socket socket) {
        try (socket) {
            InputStream in = socket.getInputStream();
            OutputStream out = socket.getOutputStream();
            while (true) {
                String requestLine = readLine(in);
                if (requestLine == null) {
                    return;
                }
                long contentLength = 0;
                boolean awsChunked = false;
                String header;
                while ((header = readLine(in)) != null && !header.isEmpty()) {
                    String lower = header.toLowerCase(Locale.ROOT);
                    if (lower.startsWith("content-length:")) {
                        contentLength = Long.parseLong(header.substring(15).trim());
                    } else if (lower.startsWith("content-encoding:") && lower.contains("aws-chunked")) {
                        awsChunked = true;
                    }
                }
                if (!requestLine.startsWith("PUT")) {
                    out.write("HTTP/1.1 200 OK\r\nContent-Length: 0\r\n\r\n".getBytes(StandardCharsets.ISO_8859_1));
                    out.flush();
                    continue;
                }
                if (putHits.incrementAndGet() == 1) {
                    // 응답 없이 붙잡아 둔다 — 클라이언트가 socket-timeout 으로 끊을 때까지
                    Thread.sleep(5_000);
                    return;
                }
                byte[] body = in.readNBytes((int) contentLength);
                received.add(awsChunked ? decodeAwsChunked(body) : body);
                out.write("HTTP/1.1 200 OK\r\nETag: \"etag-ok\"\r\nContent-Length: 0\r\n\r\n"
                        .getBytes(StandardCharsets.ISO_8859_1));
                out.flush();
            }
        } catch (IOException | InterruptedException ignored) {
            // 클라이언트가 연결을 닫음
        }
    }

    private static String readLine(InputStream in) throws IOException {
        ByteArrayOutputStream line = new ByteArrayOutputStream();
        int b;
        while ((b = in.read()) != -1) {
            if (b == '\n') {
                byte[] bytes = line.toByteArray();
                int len = bytes.length > 0 && bytes[bytes.length - 1] == '\r' ? bytes.length - 1 : bytes.length;
                return new String(bytes, 0, len, StandardCharsets.ISO_8859_1);
            }
            line.write(b);
        }
        return line.size() == 0 ? null : line.toString(StandardCharsets.ISO_8859_1);
    }

    /** aws-chunked 본문(크기;chunk-signature=..\r\n데이터\r\n ... 0;..\r\n 트레일러)에서 데이터만 꺼낸다 */
    private static byte[] decodeAwsChunked(byte[] body) throws IOException {
        InputStream in = new ByteArrayInputStream(body);
        ByteArrayOutputStream data = new ByteArrayOutputStream();
        String sizeLine;
        while ((sizeLine = readLine(in)) != null) {
            int size = Integer.parseInt(sizeLine.split(";")[0].trim(), 16);
            if (size == 0) {
                break;
            }
            data.write(in.readNBytes(size));
            readLine(in);
        }
        return data.toByteArray();
    }

    @SuppressWarnings("unchecked")
    private static <T> ObjectProvider<T> provider() {
        ObjectProvider<T> provider = Mockito.mock(ObjectProvider.class);
        Mockito.doNothing().when(provider).ifAvailable(Mockito.any());
        return provider;
    }
}
