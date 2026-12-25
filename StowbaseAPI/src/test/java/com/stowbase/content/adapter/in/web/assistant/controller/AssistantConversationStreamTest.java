package com.stowbase.content.adapter.in.web.assistant.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.stowbase.content.adapter.in.web.assistant.request.ConversationReplyRequest;
import com.stowbase.content.adapter.in.web.assistant.request.ConversationStartRequest;
import com.stowbase.content.adapter.in.web.assistant.response.AssistantStartResponse;
import com.stowbase.content.adapter.in.web.assistant.response.AssistantTurnResponse;
import com.stowbase.content.adapter.in.web.assistant.usecase.AssistantUseCase;
import com.stowbase.content.docai.assistant.AssistantService;
import com.stowbase.content.docai.assistant.AssistantViews.Started;
import com.stowbase.content.docai.assistant.AssistantViews.TurnView;
import com.stowbase.content.docai.assistant.Conversation;
import com.stowbase.content.docai.assistant.Turn;
import com.stowbase.content.docai.qa.QaStatus;
import com.stowbase.drive.partition.PartitionKey;
import com.stowbase.identity.security.CustomUserDetails;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.function.Consumer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletResponse;
import tools.jackson.databind.json.JsonMapper;

/** 스트리밍 API 가 요청을 그대로 넘기고, done 이 스트리밍 아닌 API 의 data 와 같은지 */
class AssistantConversationStreamTest {

    private static final Instant NOW = Instant.parse("2026-12-25T01:02:03Z");
    private static final TurnView TURN = new TurnView(
            new Turn(70, "질문", "질문", QaStatus.ANSWERED, "답 [1]", List.of(), "m", null, List.of(), NOW),
            List.of(),
            List.of());

    private final JsonMapper jsonMapper = new JsonMapper();
    private final AssistantService service = mock(AssistantService.class);
    private final AssistantUseCase useCase = mock(AssistantUseCase.class);
    private final CustomUserDetails me = mock(CustomUserDetails.class);
    private final MockHttpServletResponse response = new MockHttpServletResponse();
    private final AssistantConversationController controller = new AssistantConversationController(useCase, jsonMapper);

    @BeforeEach
    void setUp() {
        when(useCase.service()).thenReturn(service);
        when(me.getUserSeq()).thenReturn(10);
        when(me.getTenantSeq()).thenReturn(1);
    }

    @Test
    void 대화를_만들며_흘려_준다() throws Exception {
        var started = new Started(new Conversation(7, 10, 1, "질문", List.of(), 1, NOW, NOW), List.of(), TURN);
        when(service.start(eq(10), eq(1), eq("질문"), isNull(), eq(List.of(new PartitionKey(20, 60))), any()))
                .thenAnswer(inv -> {
                    inv.<Consumer<String>>getArgument(5).accept("답");
                    return started;
                });

        controller.startStream(
                jsonMapper.readValue(
                        "{\"question\":\"질문\",\"scope\":[{\"ss\":20,\"resourceSeq\":60}]}",
                        ConversationStartRequest.class),
                me,
                response);

        assertThat(body()).isEqualTo(events(AssistantStartResponse.from(started)));
    }

    @Test
    void 이어_물으며_흘려_준다() throws Exception {
        when(service.reply(eq(10), eq(1), eq(7L), eq("질문"), isNull(), any())).thenAnswer(inv -> {
            inv.<Consumer<String>>getArgument(5).accept("답");
            return TURN;
        });

        controller.replyStream(
                7, jsonMapper.readValue("{\"question\":\"질문\"}", ConversationReplyRequest.class), me, response);

        assertThat(body()).isEqualTo(events(AssistantTurnResponse.from(TURN)));
    }

    private String events(Object done) {
        return "event: delta\ndata: {\"text\":\"답\"}\n\nevent: done\ndata: " + jsonMapper.writeValueAsString(done)
                + "\n\n";
    }

    private String body() {
        return new String(response.getContentAsByteArray(), StandardCharsets.UTF_8);
    }
}
