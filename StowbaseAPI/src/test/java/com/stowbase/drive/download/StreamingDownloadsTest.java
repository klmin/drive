package com.stowbase.drive.download;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.stowbase.common.exception.ApiGlobalExceptionHandler;
import com.stowbase.common.exception.ApiRuntimeException;
import com.stowbase.common.file.model.FileData;
import com.stowbase.common.file.model.FileOpener;
import com.stowbase.common.file.model.FileRange;
import com.stowbase.drive.resource.util.ResourceUtil;
import com.stowbase.drive.resource.util.exception.ResourceUtilErrorCode;
import com.stowbase.drive.storage.exception.RangeNotSatisfiableException;
import com.stowbase.drive.storage.exception.StorageErrorCode;
import com.stowbase.drive.storage.exception.StorageException;
import com.stowbase.drive.storage.exception.StorageExceptionHandler;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;
import software.amazon.awssdk.http.Abortable;

@DisplayName("StreamingDownloads — 파일은 본문 스레드에서 열고, 연 응답으로 헤더를 정한다")
class StreamingDownloadsTest {

    private static final String FILE_NAME = "분기 보고서.pdf";
    private static final byte[] BODY = {1, 2, 3};

    /** S3 ResponseInputStream 처럼 Abortable — abort·close 순서를 기록한다 */
    static class TrackingStream extends ByteArrayInputStream implements Abortable {
        final List<String> calls = new ArrayList<>();
        private final IOException failure;

        TrackingStream(byte[] data, IOException failure) {
            super(data);
            this.failure = failure;
        }

        @Override
        public long transferTo(OutputStream out) throws IOException {
            if (failure != null) {
                out.write(read()); // 일부를 보낸 뒤 끊긴다
                throw failure;
            }
            return super.transferTo(out);
        }

        @Override
        public void abort() {
            calls.add("abort");
        }

        @Override
        public void close() {
            calls.add("close");
        }
    }

    @RestController
    static class DownloadController {
        FileOpener opener;

        @GetMapping("/file")
        ResponseEntity<StreamingResponseBody> file(HttpServletResponse response) {
            return StreamingDownloads.of(FILE_NAME, opener, response);
        }

        @GetMapping("/resumable")
        ResponseEntity<StreamingResponseBody> resumable(HttpServletRequest request, HttpServletResponse response) {
            return StreamingDownloads.resumable(FILE_NAME, opener, request, response);
        }
    }

    private final DownloadController controller = new DownloadController();
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new StorageExceptionHandler(), new ApiGlobalExceptionHandler())
                .build();
    }

    @Test
    @DisplayName("연 응답의 타입·길이와 파일 이름으로 헤더를 쓰고 본문을 보낸 뒤 닫는다(abort 없음)")
    void sendsWithOpenedHeaders() throws Exception {
        TrackingStream stored = new TrackingStream(BODY, null);
        controller.opener = range -> new FileData("application/pdf", stored, BODY.length);

        mockMvc.perform(asyncDispatch(startDownload()))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", "application/pdf"))
                .andExpect(header().longValue("Content-Length", BODY.length))
                .andExpect(header().string(
                                "Content-Disposition",
                                ResourceUtil.createContentDisposition(FILE_NAME).toString()))
                .andExpect(content().bytes(BODY));

        assertThat(stored.calls).containsExactly("close");
    }

    @Test
    @DisplayName("응답을 만들 때는 파일을 열지 않는다 — 풀이 거절하면(503) 스토리지를 부르지 않는다")
    void buildingResponseDoesNotOpen() {
        StreamingDownloads.of(
                FILE_NAME,
                range -> {
                    throw new AssertionError("요청 스레드에서 열면 안 된다");
                },
                new MockHttpServletResponse());
    }

    @Test
    @DisplayName("열다가 실패하면(객체 없음) 다운로드 헤더 없이 오류 JSON 을 쓴다")
    void openFailureWritesErrorJson() throws Exception {
        controller.opener = range -> {
            throw StorageException.type(StorageErrorCode.NO_SUCH_KEY);
        };

        mockMvc.perform(asyncDispatch(startDownload()))
                .andExpect(status().isNotFound())
                .andExpect(header().doesNotExist("Content-Disposition"))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.errorCode").value(StorageErrorCode.NO_SUCH_KEY.getErrorCode()));
    }

    @Test
    @DisplayName("저장된 타입이 깨져 있어도 octet-stream 으로 보내고 스트림을 닫는다")
    void invalidStoredContentTypeFallsBackToOctetStream() throws Exception {
        TrackingStream stored = new TrackingStream(BODY, null);
        controller.opener = range -> new FileData("not a media type", stored, BODY.length);

        mockMvc.perform(asyncDispatch(startDownload()))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", "application/octet-stream"))
                .andExpect(content().bytes(BODY));

        assertThat(stored.calls).containsExactly("close");
    }

    @Test
    @DisplayName("보내다 끊기면 닫기 전에 abort 한다 — close 가 남은 본문을 끝까지 읽지 않게")
    void transferFailureAbortsBeforeClose() {
        TrackingStream stored = new TrackingStream(BODY, new IOException("Broken pipe"));

        assertThatThrownBy(() -> StreamingDownloads.send(
                        range -> new FileData("application/pdf", stored, BODY.length),
                        null,
                        new MockHttpServletResponse(),
                        new ByteArrayOutputStream()))
                .isInstanceOf(ApiRuntimeException.class)
                .satisfies(e -> assertThat(((ApiRuntimeException) e).getCode())
                        .isEqualTo(ResourceUtilErrorCode.FILE_STREAM_TRANSFER_FAILED));

        assertThat(stored.calls).containsExactly("abort", "close");
    }

    @Test
    @DisplayName("커밋 전에 보내다 끊기면 파일 헤더와 버퍼의 부분 본문을 비운다 — 오류 JSON 이 파일 크기·이름을 달고 나가지 않게")
    void transferFailureBeforeCommitClearsEntityHeaders() {
        MockHttpServletResponse response = new MockHttpServletResponse();
        response.setHeader("Content-Disposition", "attachment; filename=a.pdf");
        response.setHeader("Vary", "Origin");
        TrackingStream stored = new TrackingStream(BODY, new IOException("read timeout"));

        assertThatThrownBy(() -> StreamingDownloads.send(
                        range -> new FileData("application/pdf", stored, BODY.length),
                        null,
                        response,
                        response.getOutputStream()))
                .isInstanceOf(ApiRuntimeException.class);

        assertThat(response.isCommitted()).isFalse();
        assertThat(response.getHeader("Content-Disposition")).isNull();
        assertThat(response.getHeader("Content-Length")).isNull();
        assertThat(response.getContentType()).isNull();
        assertThat(response.getContentAsByteArray()).isEmpty();
        assertThat(response.getHeader("Vary")).isEqualTo("Origin");
    }

    @Test
    @DisplayName("이어받기 — 구간만 열렸으면 206 + Content-Range·ETag")
    void partialContent() throws Exception {
        TrackingStream stored = new TrackingStream(BODY, null);
        controller.opener = range -> {
            assertThat(range).isEqualTo(new FileRange("bytes=7-", "\"abc\"", FileRange.OnMismatch.SEND_FULL));
            return new FileData("application/pdf", stored, BODY.length, "\"abc\"", "bytes 7-9/10");
        };

        mockMvc.perform(asyncDispatch(startResumable("bytes=7-", "\"abc\"")))
                .andExpect(status().isPartialContent())
                .andExpect(header().string("Content-Range", "bytes 7-9/10"))
                .andExpect(header().string("ETag", "\"abc\""))
                .andExpect(header().string("Accept-Ranges", "bytes"))
                .andExpect(header().longValue("Content-Length", BODY.length))
                .andExpect(content().bytes(BODY));
    }

    @Test
    @DisplayName("이어받기 — 스토리지가 전체를 열었으면(내용이 바뀜) 200 으로 처음부터 보낸다")
    void changedContentSendsFull() throws Exception {
        controller.opener =
                range -> new FileData("application/pdf", new TrackingStream(BODY, null), BODY.length, "\"new\"", null);

        mockMvc.perform(asyncDispatch(startResumable("bytes=2-", "\"old\"")))
                .andExpect(status().isOk())
                .andExpect(header().doesNotExist("Content-Range"))
                .andExpect(header().string("ETag", "\"new\""))
                .andExpect(content().bytes(BODY));
    }

    @Test
    @DisplayName("이어받기 — 구간이 파일 밖이면 416 + 실제 크기, 파일 헤더 없는 오류 JSON")
    void unsatisfiableRange() throws Exception {
        controller.opener = range -> {
            throw new RangeNotSatisfiableException(10);
        };

        mockMvc.perform(asyncDispatch(startResumable("bytes=10-", null)))
                .andExpect(status().isRequestedRangeNotSatisfiable())
                .andExpect(header().string("Content-Range", "bytes */10"))
                .andExpect(header().doesNotExist("Content-Disposition"))
                .andExpect(header().doesNotExist("Accept-Ranges"))
                .andExpect(jsonPath("$.errorCode").value(StorageErrorCode.RANGE_NOT_SATISFIABLE.getErrorCode()));
    }

    private MvcResult startResumable(String range, String ifRange) throws Exception {
        var request = get("/resumable").header("Range", range);
        if (ifRange != null) {
            request.header("If-Range", ifRange);
        }
        return mockMvc.perform(request).andExpect(request().asyncStarted()).andReturn();
    }

    private MvcResult startDownload() throws Exception {
        return mockMvc.perform(get("/file")).andExpect(request().asyncStarted()).andReturn();
    }
}
