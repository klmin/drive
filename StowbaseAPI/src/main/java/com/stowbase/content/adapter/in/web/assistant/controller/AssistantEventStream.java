package com.stowbase.content.adapter.in.web.assistant.controller;

import com.stowbase.common.exception.ApiExceptionResponse;
import com.stowbase.common.exception.ApiRuntimeException;
import com.stowbase.common.exception.GlobalErrorCode;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Function;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import tools.jackson.databind.json.JsonMapper;

/**
 * 답변을 만들어지는 대로 보내는 SSE 응답 — {@code delta}(글자 조각) 0개 이상 뒤에 {@code done}(완성된 결과) 또는 {@code error}(오류 본문) 하나.
 * <p>
 * 요청 스레드에서 바로 쓴다(답을 한 번에 줄 때와 스레드를 잡는 시간이 같고, 로그인·테넌트 정보가 그대로다).
 * 첫 이벤트를 보내기 전에는 응답을 열지 않으므로 그 전의 오류는 다른 API 와 같은 상태 코드·JSON 으로 나간다.
 * 받는 쪽이 끊어도 답변은 끝까지 만든다 — 대화에 저장되어 다시 열면 볼 수 있다.
 */
@Slf4j
@RequiredArgsConstructor
class AssistantEventStream {

    private final HttpServletResponse response;
    private final JsonMapper jsonMapper;
    private boolean opened;
    private boolean disconnected;

    /** @param work 조각을 받을 곳을 넘겨받아 일하고 완성된 결과를 돌려준다 */
    void run(Function<Consumer<String>, Object> work) {
        Object result;
        try {
            result = work.apply(text -> send("delta", Map.of("text", text)));
        } catch (RuntimeException e) {
            if (!opened) {
                throw e;
            }
            send("error", errorBody(e));
            return;
        }
        send("done", result);
    }

    private void send(String event, Object data) {
        if (disconnected) {
            return;
        }
        // JSON 은 줄바꿈을 이스케이프하므로 data 는 늘 한 줄이다
        byte[] bytes = ("event: " + event + "\ndata: " + jsonMapper.writeValueAsString(data) + "\n\n")
                .getBytes(StandardCharsets.UTF_8);
        if (!opened) {
            opened = true;
            response.setContentType(MediaType.TEXT_EVENT_STREAM_VALUE);
            response.setHeader("X-Accel-Buffering", "no"); // 앞단 nginx 가 모았다 보내지 않게
        }
        try {
            response.getOutputStream().write(bytes);
            response.flushBuffer();
        } catch (IOException e) {
            disconnected = true;
            log.debug("[Assistant] client disconnected, finishing the answer without it");
        }
    }

    private static ApiExceptionResponse errorBody(RuntimeException e) {
        if (e instanceof ApiRuntimeException api) {
            log.warn("[Assistant] failed while streaming: {}", api.getCode().getErrorCode());
            return ApiExceptionResponse.of(api.getCode());
        }
        log.error("[Assistant] failed while streaming", e);
        return ApiExceptionResponse.of(GlobalErrorCode.INTERNAL_SERVER_ERROR);
    }
}
