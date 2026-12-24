package com.stowbase.content.docai.llm;

import static org.assertj.core.api.Assertions.assertThat;

import com.sun.net.httpserver.HttpServer;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class ChatCallOptionsTest {

    @Test
    void 제공자_옵션_타입과_설정한_모델명을_유지하고_출력_상한은_max_completion_tokens() {
        // OpenAiChatModel 은 OpenAiChatOptions 가 아니면 ClassCastException — 범용 ChatOptions.builder() 로 만들면 실호출이 깨진다
        // gpt-5.x 는 max_tokens 를 거부한다(400) — gpt-4.x 도 받는 max_completion_tokens 로만 보낸다
        var options = (OpenAiChatOptions) ChatCallOptions.of(
                model(OpenAiChatOptions.builder().model("gpt-4.1-mini").maxTokens(9)), 500, 0.1);

        assertThat(options.getModel()).isEqualTo("gpt-4.1-mini");
        assertThat(options.getMaxTokens()).isNull();
        assertThat(options.getMaxCompletionTokens()).isEqualTo(500);
        assertThat(options.getTemperature()).isEqualTo(0.1);
        assertThat(options.getReasoningEffort()).isNull();
    }

    @Test
    void 추론_강도가_비었으면_보내지_않고_none_이면_temperature_를_보낸다() {
        // gpt-4.x 는 reasoning_effort 를 거부한다 — 환경변수를 비워 둔 기본(빈 문자열)은 빼고 보낸다
        var blank = (OpenAiChatOptions) ChatCallOptions.of(
                model(OpenAiChatOptions.builder().model("gpt-4.1-mini").reasoningEffort(" ")), 500, 0.1);
        var none = (OpenAiChatOptions) ChatCallOptions.of(
                model(OpenAiChatOptions.builder().model("gpt-5.5").reasoningEffort("none")), 500, 0.1);

        assertThat(blank.getReasoningEffort()).isNull();
        assertThat(none.getReasoningEffort()).isEqualTo("none");
        assertThat(none.getTemperature()).isEqualTo(0.1);
    }

    @Test
    void 추론을_켜면_temperature_를_빼고_보낸다() {
        // 추론 모델은 temperature 기본값(1) 외에는 400
        var options = (OpenAiChatOptions) ChatCallOptions.of(
                model(OpenAiChatOptions.builder().model("gpt-5.5").reasoningEffort("low")), 500, 0.1);

        assertThat(options.getReasoningEffort()).isEqualTo("low");
        assertThat(options.getTemperature()).isNull();
        assertThat(options.getMaxCompletionTokens()).isEqualTo(500);
    }

    @Test
    void 다른_모델로_부르면_그_모델의_추론_강도만_쓴다() {
        // Q&A 는 gpt-5.5(none), 라우터는 gpt-4.1-mini — gpt-4.x 에 reasoning_effort 가 가면 400
        ChatModel qa = model(OpenAiChatOptions.builder().model("gpt-5.5").reasoningEffort("none"));
        var router = (OpenAiChatOptions)
                ChatCallOptions.builder(qa, "gpt-4.1-mini", "", 300, 0.0).build();
        // 거꾸로 Q&A 는 gpt-4.1-mini, 라우터는 추론을 켠 gpt-5.5 — temperature 가 가면 400
        ChatModel qa4 = model(OpenAiChatOptions.builder().model("gpt-4.1-mini"));
        var reasoningRouter = (OpenAiChatOptions)
                ChatCallOptions.builder(qa4, "gpt-5.5", "low", 300, 0.0).build();

        assertThat(router.getModel()).isEqualTo("gpt-4.1-mini");
        assertThat(router.getReasoningEffort()).isNull();
        assertThat(router.getTemperature()).isZero();
        assertThat(reasoningRouter.getModel()).isEqualTo("gpt-5.5");
        assertThat(reasoningRouter.getReasoningEffort()).isEqualTo("low");
        assertThat(reasoningRouter.getTemperature()).isNull();
    }

    @Test
    void 실제_요청에_비운_값이_기본_옵션에서_되살아나지_않는다() throws Exception {
        // 호출 옵션의 null 이 기본 옵션 값으로 채워지면 gpt-4.x 에 reasoning_effort:"", 추론 모델에 temperature·max_tokens 가 나가 400
        var bodies = new ArrayList<String>();
        HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            bodies.add(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            byte[] reply = COMPLETION.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, reply.length);
            exchange.getResponseBody().write(reply);
            exchange.close();
        });
        server.start();
        try {
            // yml 기본값 그대로 — 환경변수를 비우면 reasoning-effort 는 빈 문자열로 바인딩된다
            OpenAiChatModel gpt4 = openAi(
                    server,
                    OpenAiChatOptions.builder()
                            .model("gpt-4.1-mini")
                            .reasoningEffort("")
                            .temperature(0.7)
                            .maxTokens(999));
            gpt4.call(new Prompt("hi", ChatCallOptions.of(gpt4, 500, 0.1)));
            OpenAiChatModel gpt5 = openAi(
                    server,
                    OpenAiChatOptions.builder()
                            .model("gpt-5.5")
                            .reasoningEffort("low")
                            .temperature(0.7)
                            .maxTokens(999));
            gpt5.call(new Prompt("hi", ChatCallOptions.of(gpt5, 500, 0.1)));
        } finally {
            server.stop(0);
        }

        JsonNode gpt4 = JSON.readTree(bodies.get(0));
        JsonNode gpt5 = JSON.readTree(bodies.get(1));
        assertThat(gpt4.has("reasoning_effort")).isFalse();
        assertThat(gpt4.has("max_tokens")).isFalse();
        assertThat(gpt4.path("max_completion_tokens").asInt()).isEqualTo(500);
        assertThat(gpt4.path("temperature").asDouble()).isEqualTo(0.1);
        assertThat(gpt5.path("reasoning_effort").asString()).isEqualTo("low");
        assertThat(gpt5.has("temperature")).isFalse();
        assertThat(gpt5.has("max_tokens")).isFalse();
        assertThat(gpt5.path("max_completion_tokens").asInt()).isEqualTo(500);
    }

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final String COMPLETION = """
            {"id":"c1","object":"chat.completion","created":1,"model":"m","choices":[{"index":0,
             "message":{"role":"assistant","content":"ok"},"finish_reason":"stop"}],
             "usage":{"prompt_tokens":1,"completion_tokens":1,"total_tokens":2}}""";

    private static OpenAiChatModel openAi(HttpServer server, OpenAiChatOptions.Builder defaults) {
        return OpenAiChatModel.builder()
                .options(defaults.apiKey("test")
                        .maxRetries(0)
                        .baseUrl("http://127.0.0.1:" + server.getAddress().getPort() + "/v1")
                        .build())
                .build();
    }

    private static ChatModel model(OpenAiChatOptions.Builder defaults) {
        ChatOptions options = defaults.build();
        return new ChatModel() {
            @Override
            public ChatResponse call(Prompt prompt) {
                throw new UnsupportedOperationException();
            }

            @Override
            public ChatOptions getOptions() {
                return options;
            }
        };
    }
}
