package com.thinkfree.drive.global.exception;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@DisplayName("ApiGlobalExceptionHandler — 실행기 포화(TaskRejectedException)는 503")
class ApiGlobalExceptionHandlerTaskRejectedTest {

    @RestController
    static class RejectingController {
        @GetMapping("/rejected")
        String rejected() {
            throw new TaskRejectedException("All download stream threads are busy");
        }
    }

    @Test
    @DisplayName("다운로드 스트림 스레드가 모두 사용 중이면 503 RESPONSE_004")
    void taskRejectedIs503() throws Exception {
        MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new RejectingController())
                .setControllerAdvice(new ApiGlobalExceptionHandler())
                .build();

        mockMvc.perform(get("/rejected"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.errorCode").value(GlobalErrorCode.SERVICE_UNAVAILABLE.getErrorCode()));
    }

    @Test
    @DisplayName("503 을 쓰기 전에 다운로드의 Content-Length·Content-Disposition 을 지우고 다른 헤더는 남긴다")
    void rejectionClearsDownloadHeaders() {
        MockHttpServletResponse response = new MockHttpServletResponse();
        response.setStatus(200);
        response.setContentLengthLong(10_000_000L);
        response.setContentType("application/octet-stream");
        response.setHeader("Content-Disposition", "attachment; filename=\"big.bin\"");
        response.addHeader("Vary", "Origin");
        response.addHeader("Access-Control-Allow-Origin", "https://drive.example");

        new ApiGlobalExceptionHandler().handleTaskRejectedException(new TaskRejectedException("busy"), response);

        assertThat(response.getHeader("Content-Length")).isNull();
        assertThat(response.getHeader("Content-Disposition")).isNull();
        assertThat(response.getContentType()).isNull();
        assertThat(response.getHeader("Vary")).isEqualTo("Origin");
        assertThat(response.getHeader("Access-Control-Allow-Origin")).isEqualTo("https://drive.example");
    }
}
