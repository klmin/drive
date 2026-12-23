package com.thinkfree.drive.api.response;

import com.thinkfree.drive.common.file.model.FileData;
import com.thinkfree.drive.common.file.model.FileOpener;
import com.thinkfree.drive.common.file.model.FileRange;
import com.thinkfree.drive.global.exception.ApiRuntimeException;
import com.thinkfree.drive.storage.exception.RangeNotSatisfiableException;
import com.thinkfree.drive.util.ResourceUtil;
import com.thinkfree.drive.util.exception.ResourceUtilErrorCode;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.InvalidMediaTypeException;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;
import software.amazon.awssdk.http.Abortable;

/**
 * 단일 파일 다운로드 응답 — 파일은 본문을 보내는 스레드(다운로드 스트림 풀, {@code StreamingAsyncConfig})에서만 연다.
 *
 * <p>요청 스레드는 권한·악성코드·감사 판단만 끝내고 {@link FileOpener} 를 넘긴다. 그래서
 * <ul>
 *   <li>풀이 차서 제출이 거절되면(503) 스토리지를 열기 전이라 정리할 것이 없다. 동시 GetObject 수 ≤ 풀 최대 스레드 수.
 *       (요청 스레드에서 열던 때는 거절될 요청도 S3 연결을 잡았다 — 2026-12-10 동시 200명 측정: S3 사용 중 연결 최대 199)</li>
 *   <li>Content-Type·Content-Length 는 연 응답(S3 GetObject 헤더)으로 첫 바이트 전에 정한다 — 같은 호출로 받은 실제 객체의 값이다.
 *       Spring 은 응답 헤더를 본문 스레드에서 {@code writeTo} 직전에 쓰고, 첫 바이트를 쓰기 전까지 응답은 커밋되지 않는다.</li>
 *   <li>열다가 실패하면(객체 없음 등) 다운로드 헤더를 지우고 예외를 던진다 — 예외 처리기가 평소처럼 오류 JSON 을 쓴다.</li>
 *   <li>보내다 실패하면(클라이언트 끊김 등) 닫기 <b>전에</b> abort 한다 — Apache 클라이언트의 close 는 연결을 재사용하려고
 *       남은 본문을 끝까지 읽는다({@code S3ResponseStreamDrainTest}). 커밋된 뒤라 오류 JSON 은 쓸 수 없고 연결이 끊긴다.</li>
 * </ul>
 */
@Slf4j
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class StreamingDownloads {

    /** 다운로드 응답에서 본문을 설명하는 헤더 — 오류 JSON 에 남으면 길이·형식이 어긋나거나 오류가 파일로 저장된다 */
    private static final Set<String> ENTITY_HEADERS = Set.of(
            "content-length",
            "content-type",
            "content-disposition",
            "content-range",
            "content-encoding",
            "accept-ranges",
            "etag",
            "last-modified");

    /** 파일 이름만 정해 둔 200 응답. 본문 스레드가 파일을 열어 타입·길이를 채우고 보낸다 */
    public static ResponseEntity<StreamingResponseBody> of(
            String fileName, FileOpener opener, HttpServletResponse response) {
        return attachment(fileName).body(out -> send(opener, null, response, out));
    }

    /**
     * 이어받기(Range)를 지원하는 응답 — ETag 를 내려 주고, 구간 요청이면 206 으로 그 구간만 보낸다.
     * 상태도 본문 스레드에서 정한다: 구간을 보낼지 전체를 보낼지는 스토리지가 ETag 를 비교한 뒤에야 안다.
     */
    public static ResponseEntity<StreamingResponseBody> resumable(
            String fileName, FileOpener opener, HttpServletRequest request, HttpServletResponse response) {
        FileRange range = DownloadRange.from(request);
        return attachment(fileName)
                .header(HttpHeaders.ACCEPT_RANGES, "bytes")
                .body(out -> send(opener, range, response, out));
    }

    private static ResponseEntity.BodyBuilder attachment(String fileName) {
        return ResponseEntity.ok()
                .header(
                        HttpHeaders.CONTENT_DISPOSITION,
                        ResourceUtil.createContentDisposition(fileName).toString());
    }

    static void send(FileOpener opener, FileRange range, HttpServletResponse response, OutputStream out) {
        FileData file = open(opener, range, response);
        InputStream in = file.content();
        try {
            response.setContentType(mediaType(file.contentType()));
            response.setContentLengthLong(file.contentLength());
            if (file.etag() != null) {
                response.setHeader(HttpHeaders.ETAG, file.etag());
            }
            if (file.isPartial()) {
                response.setStatus(HttpStatus.PARTIAL_CONTENT.value());
                response.setHeader(HttpHeaders.CONTENT_RANGE, file.contentRange());
            }
            in.transferTo(out);
        } catch (IOException | RuntimeException e) {
            abort(in);
            clearEntityHeaders(response); // 버퍼가 아직 안 나갔으면(작은 파일·첫 read 실패) 부분 본문까지 비우고 오류 JSON 으로
            log.error("[StreamingDownloads] transfer failed", e);
            throw ApiRuntimeException.type(ResourceUtilErrorCode.FILE_STREAM_TRANSFER_FAILED);
        } finally {
            closeQuietly(in);
        }
    }

    /**
     * 커밋 전이면 본문을 설명하는 헤더만 빼고 나머지(CORS 등 필터가 단 헤더)는 되살린다.
     * 그대로 두면 오류 JSON 보다 큰 Content-Length 때문에 클라이언트가 오지 않을 바이트를 기다리거나, 작은 값이면 JSON 이 잘린다.
     */
    public static void clearEntityHeaders(HttpServletResponse response) {
        if (response.isCommitted()) {
            return;
        }
        Map<String, List<String>> kept = new LinkedHashMap<>();
        for (String name : response.getHeaderNames()) {
            if (!ENTITY_HEADERS.contains(name.toLowerCase(Locale.ROOT))) {
                kept.putIfAbsent(name, List.copyOf(response.getHeaders(name)));
            }
        }
        response.reset();
        kept.forEach((name, values) -> values.forEach(value -> response.addHeader(name, value)));
    }

    private static FileData open(FileOpener opener, FileRange range, HttpServletResponse response) {
        try {
            return opener.open(range);
        } catch (RangeNotSatisfiableException e) {
            clearEntityHeaders(response);
            response.setHeader(HttpHeaders.CONTENT_RANGE, "bytes */" + e.getSize());
            throw e;
        } catch (RuntimeException e) {
            clearEntityHeaders(response); // 첫 바이트 전 — 예외 처리기가 오류 JSON 을 쓸 수 있게
            throw e;
        }
    }

    /** 저장된 타입이 깨져 있어도 다운로드는 막지 않는다 — 형식을 모르는 바이너리로 보낸다 */
    private static String mediaType(String contentType) {
        try {
            return MediaType.parseMediaType(contentType).toString();
        } catch (InvalidMediaTypeException e) {
            log.warn("[StreamingDownloads] invalid stored content type '{}' — sending as octet-stream", contentType);
            return MediaType.APPLICATION_OCTET_STREAM_VALUE;
        }
    }

    private static void abort(InputStream in) {
        if (in instanceof Abortable abortable) {
            try {
                abortable.abort();
            } catch (RuntimeException e) {
                log.debug("[StreamingDownloads] abort failed", e);
            }
        }
    }

    private static void closeQuietly(InputStream in) {
        try {
            in.close();
        } catch (IOException | RuntimeException e) {
            log.debug("[StreamingDownloads] close failed", e);
        }
    }
}
