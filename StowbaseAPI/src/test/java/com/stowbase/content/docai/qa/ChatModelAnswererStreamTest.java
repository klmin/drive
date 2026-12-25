package com.stowbase.content.docai.qa;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.stowbase.content.docai.config.DocumentAiProperty;
import com.stowbase.content.docai.llm.LlmUsage;
import com.stowbase.content.docai.metrics.DocumentAiMetrics;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;

/** 스트리밍 답변 — 실제 OpenAI 클라이언트를 같은 형식으로 답하는 로컬 서버에 붙여 본다(외부 호출 없음) */
class ChatModelAnswererStreamTest {

    private static final List<Evidence> EVIDENCES = List.of(new Evidence(1, "q3.pdf", 2, "매출 20% 증가"));

    private interface Reply {
        void write(OutputStream out) throws Exception;
    }

    private HttpServer server;
    private volatile Reply reply;
    private volatile String request;
    private final List<String> received = new ArrayList<>();

    @BeforeEach
    void setUp() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", this::handle);
        server.start();
    }

    @AfterEach
    void tearDown() {
        server.stop(0);
    }

    @Test
    void 조각을_오는_대로_넘기고_마지막에_온_토큰_수까지_모은다() {
        var firstSeen = new CountDownLatch(1);
        reply = out -> {
            chunk(out, "매출은 ", null);
            // 받는 쪽이 첫 조각을 처리해야 다음을 보낸다 — 모았다 한 번에 주는 구현이면 여기서 멈춘다
            assertThat(firstSeen.await(5, TimeUnit.SECONDS)).isTrue();
            chunk(out, "20% 늘었습니다 [1].", null);
            chunk(out, "", "stop");
            usage(out);
        };

        AnswerResult result = answerer().answer("매출?", List.of(), EVIDENCES, text -> {
            received.add(text);
            firstSeen.countDown();
        });

        assertThat(received).containsExactly("매출은 ", "20% 늘었습니다 [1].");
        assertThat(result).isEqualTo(new AnswerResult("매출은 20% 늘었습니다 [1].", "gpt-test", new LlmUsage(120, 30)));
        assertThat(request).contains("\"stream\":true", "\"include_usage\":true");
    }

    @Test
    void 출력_상한에_걸려_잘린_답과_빈_답은_실패로_다룬다() {
        reply = out -> {
            chunk(out, "매출은", null);
            chunk(out, "", "length");
            usage(out);
        };
        assertThatThrownBy(this::ask).hasMessageContaining("truncated");

        reply = out -> {
            chunk(out, "", "stop");
            usage(out);
        };
        assertThatThrownBy(this::ask).hasMessageContaining("empty");
    }

    @Test
    void 도중에_끊기면_받은_데까지를_답으로_쓰지_않는다() {
        reply = out -> {
            chunk(out, "매출은 ", null);
            throw new IOException("cut");
        };
        assertThatThrownBy(this::ask).isInstanceOf(RuntimeException.class);
        assertThat(received).containsExactly("매출은 ");
    }

    @Test
    void 끝난_표시_없이_스트림이_닫혀도_답으로_쓰지_않는다() {
        reply = out -> chunk(out, "매출은 ", null);
        assertThatThrownBy(this::ask).isInstanceOf(RuntimeException.class);
    }

    @Test
    void 제공자가_멈추면_시간_제한에_실패한다() {
        reply = out -> {
            chunk(out, "매출은 ", null);
            Thread.sleep(5_000);
        };
        long started = System.nanoTime();
        assertThatThrownBy(this::ask).isInstanceOf(RuntimeException.class);
        assertThat(Duration.ofNanos(System.nanoTime() - started)).isLessThan(Duration.ofSeconds(4));
    }

    private AnswerResult ask() {
        return answerer().answer("매출?", List.of(), EVIDENCES, received::add);
    }

    private ChatModelAnswerer answerer() {
        var options = OpenAiChatOptions.builder()
                .baseUrl("http://127.0.0.1:" + server.getAddress().getPort() + "/v1")
                .apiKey("test")
                .model("gpt-test")
                .timeout(Duration.ofSeconds(2))
                .maxRetries(0)
                .build();
        return new ChatModelAnswerer(
                OpenAiChatModel.builder().options(options).build(),
                new DocumentAiProperty.Qa(30, 6, 2, 0.3, 60, 1000, 500, 3, 600, 200),
                new DocumentAiMetrics(new SimpleMeterRegistry()));
    }

    private void handle(HttpExchange exchange) throws IOException {
        request = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "text/event-stream");
        exchange.sendResponseHeaders(200, 0);
        try (OutputStream out = exchange.getResponseBody()) {
            reply.write(out);
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException(e);
        }
    }

    private static void chunk(OutputStream out, String text, String finishReason) throws IOException {
        event(
                out,
                "\"choices\":[{\"index\":0,\"delta\":{\"role\":\"assistant\",\"content\":\"" + text
                        + "\"},\"finish_reason\":" + (finishReason == null ? "null" : "\"" + finishReason + "\"")
                        + "}]");
    }

    private static void usage(OutputStream out) throws IOException {
        event(out, "\"choices\":[],\"usage\":{\"prompt_tokens\":120,\"completion_tokens\":30,\"total_tokens\":150}");
        out.write("data: [DONE]\n\n".getBytes(StandardCharsets.UTF_8));
    }

    private static void event(OutputStream out, String body) throws IOException {
        out.write(("data: {\"id\":\"c1\",\"object\":\"chat.completion.chunk\",\"created\":1,\"model\":\"gpt-test\","
                        + body + "}\n\n")
                .getBytes(StandardCharsets.UTF_8));
        out.flush();
    }
}
