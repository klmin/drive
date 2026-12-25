package com.stowbase.content.adapter.in.web.assistant.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.stowbase.common.exception.ApiRuntimeException;
import com.stowbase.content.docai.exception.DocumentAiErrorCode;
import jakarta.servlet.ServletOutputStream;
import jakarta.servlet.WriteListener;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletResponse;
import tools.jackson.databind.json.JsonMapper;

class AssistantEventStreamTest {

    private final MockHttpServletResponse response = new MockHttpServletResponse();
    private final AssistantEventStream events = new AssistantEventStream(response, new JsonMapper());

    @Test
    void 조각을_만들어지는_대로_보내고_완성된_결과로_끝낸다() {
        events.run(onText -> {
            onText.accept("첫 줄\n");
            assertThat(body()).as("다음 조각을 기다리지 않고 나간다").isEqualTo("event: delta\ndata: {\"text\":\"첫 줄\\n\"}\n\n");
            assertThat(response.isCommitted()).isTrue();
            onText.accept("둘");
            return Map.of("turnSeq", 7);
        });

        assertThat(response.getContentType()).startsWith("text/event-stream");
        assertThat(response.getHeader("X-Accel-Buffering")).isEqualTo("no");
        assertThat(body()).endsWith("data: {\"text\":\"둘\"}\n\nevent: done\ndata: {\"turnSeq\":7}\n\n");
    }

    @Test
    void 첫_조각_전의_오류는_그대로_던져_상태_코드로_나가게_한다() {
        assertThatThrownBy(() -> events.run(onText -> {
                    throw ApiRuntimeException.type(DocumentAiErrorCode.SCOPE_FORBIDDEN);
                }))
                .hasFieldOrPropertyWithValue("code", DocumentAiErrorCode.SCOPE_FORBIDDEN);
        assertThat(response.isCommitted()).isFalse();
    }

    @Test
    void 보내던_중의_오류는_error_로_알리고_내부_메시지는_감춘다() {
        events.run(onText -> {
            onText.accept("가");
            throw ApiRuntimeException.type(DocumentAiErrorCode.ANSWER_FAILED);
        });
        assertThat(body()).contains("event: error\ndata: {", "\"code\":502", "DOCUMENT_AI_006", "\"result\":false");
        assertThat(body()).doesNotContain("event: done");

        var other = new MockHttpServletResponse();
        new AssistantEventStream(other, new JsonMapper()).run(onText -> {
            onText.accept("가");
            throw new IllegalStateException("jdbc secret");
        });
        assertThat(new String(other.getContentAsByteArray(), StandardCharsets.UTF_8))
                .contains("event: error", "RESPONSE_001")
                .doesNotContain("jdbc secret");
    }

    @Test
    void 받는_쪽이_끊어도_일은_끝까지_한다() {
        var writes = new AtomicInteger();
        var finished = new AtomicInteger();
        var broken = new MockHttpServletResponse() {
            @Override
            public ServletOutputStream getOutputStream() {
                return new ServletOutputStream() {
                    @Override
                    public boolean isReady() {
                        return true;
                    }

                    @Override
                    public void setWriteListener(WriteListener listener) {}

                    @Override
                    public void write(int b) throws IOException {
                        writes.incrementAndGet();
                        throw new IOException("Broken pipe");
                    }
                };
            }
        };

        new AssistantEventStream(broken, new JsonMapper()).run(onText -> {
            onText.accept("가");
            onText.accept("나");
            return finished.incrementAndGet();
        });

        assertThat(finished).hasValue(1);
        assertThat(writes).as("끊긴 뒤에는 다시 쓰지 않는다").hasValue(1);
    }

    private String body() {
        return new String(response.getContentAsByteArray(), StandardCharsets.UTF_8);
    }
}
