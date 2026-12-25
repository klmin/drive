package com.stowbase.content.adapter.in.web.assistant.controller;

import com.stowbase.common.page.CursorApiPage;
import com.stowbase.common.response.ApiResponse;
import com.stowbase.content.adapter.in.web.assistant.request.ConversationListRequest;
import com.stowbase.content.adapter.in.web.assistant.request.ConversationReplyRequest;
import com.stowbase.content.adapter.in.web.assistant.request.ConversationStartRequest;
import com.stowbase.content.adapter.in.web.assistant.response.AssistantConversationDetailResponse;
import com.stowbase.content.adapter.in.web.assistant.response.AssistantConversationSummaryResponse;
import com.stowbase.content.adapter.in.web.assistant.response.AssistantStartResponse;
import com.stowbase.content.adapter.in.web.assistant.response.AssistantTurnResponse;
import com.stowbase.content.adapter.in.web.assistant.usecase.AssistantUseCase;
import com.stowbase.content.docai.assistant.Conversation;
import com.stowbase.identity.security.CustomUserDetails;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.json.JsonMapper;

/**
 * AI 어시스턴트 대화(docs/design/ai-assistant.md) — 대화는 주인만 본다. 남의 대화는 404.
 * 근거 본문이 외부 AI API 로 나가므로 묻기(만들기·이어 묻기)는 테넌트가 켠 경우에만 동작한다.
 */
@RequiredArgsConstructor
@RestController
@RequestMapping("/api/v1/assistant/conversations")
@Tag(name = "AI Assistant")
public class AssistantConversationController {

    private static final String EVENTS =
            "Server-sent events: zero or more delta ({\"text\"}) with pieces of the answer, then one done with the same data as the non-streaming API, "
                    + "or one error with the usual error body (discard the pieces). Errors before the first event use the normal status code and JSON body.";

    private final AssistantUseCase assistantUseCase;
    private final JsonMapper jsonMapper;

    @Operation(
            summary = "Start a conversation",
            description =
                    "Creates a conversation and answers its first question from files you can view, optionally limited to the given files and folders. "
                            + "When natural-language search is on, a request to find files returns a file list (status FILES) instead of an answer. "
                            + "The scope is fixed for the conversation.")
    @PostMapping
    public ResponseEntity<ApiResponse<AssistantStartResponse>> start(
            @RequestBody @Valid ConversationStartRequest request, @AuthenticationPrincipal CustomUserDetails details) {
        var started = assistantUseCase
                .service()
                .start(
                        details.getUserSeq(),
                        details.getTenantSeq(),
                        request.question(),
                        request.searchCriteria(),
                        request.scopeKeys());
        return ApiResponse.success(AssistantStartResponse.from(started));
    }

    @Operation(summary = "Start a conversation (streaming)", description = EVENTS)
    @PostMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public void startStream(
            @RequestBody @Valid ConversationStartRequest request,
            @AuthenticationPrincipal CustomUserDetails details,
            HttpServletResponse response) {
        var service = assistantUseCase.service();
        new AssistantEventStream(response, jsonMapper)
                .run(onText -> AssistantStartResponse.from(service.start(
                        details.getUserSeq(),
                        details.getTenantSeq(),
                        request.question(),
                        request.searchCriteria(),
                        request.scopeKeys(),
                        onText)));
    }

    @Operation(
            summary = "Ask a follow-up question",
            description =
                    "Answers (or finds files) in the conversation's scope, using recent turns to understand references such as \"that file\". "
                            + "With criteria instead of a question, searches with those conditions directly.")
    @PostMapping("/{conversationSeq}/turns")
    public ResponseEntity<ApiResponse<AssistantTurnResponse>> reply(
            @PathVariable long conversationSeq,
            @RequestBody ConversationReplyRequest request,
            @AuthenticationPrincipal CustomUserDetails details) {
        var turn = assistantUseCase
                .service()
                .reply(
                        details.getUserSeq(),
                        details.getTenantSeq(),
                        conversationSeq,
                        request.question(),
                        request.searchCriteria());
        return ApiResponse.success(AssistantTurnResponse.from(turn));
    }

    @Operation(summary = "Ask a follow-up question (streaming)", description = EVENTS)
    @PostMapping(value = "/{conversationSeq}/turns/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public void replyStream(
            @PathVariable long conversationSeq,
            @RequestBody ConversationReplyRequest request,
            @AuthenticationPrincipal CustomUserDetails details,
            HttpServletResponse response) {
        var service = assistantUseCase.service();
        new AssistantEventStream(response, jsonMapper)
                .run(onText -> AssistantTurnResponse.from(service.reply(
                        details.getUserSeq(),
                        details.getTenantSeq(),
                        conversationSeq,
                        request.question(),
                        request.searchCriteria(),
                        onText)));
    }

    @Operation(summary = "List your conversations", description = "Most recently used first.")
    @GetMapping
    public ResponseEntity<ApiResponse<List<AssistantConversationSummaryResponse>>> list(
            @ModelAttribute ConversationListRequest request, @AuthenticationPrincipal CustomUserDetails details) {
        int size = request.pageSize();
        List<Conversation> page = assistantUseCase.service().list(details.getUserSeq(), request.toCursor(), size);
        return ApiResponse.successWithCursor(
                page.stream().map(AssistantConversationSummaryResponse::from).toList(),
                CursorApiPage.of(page, size, Conversation::updatedAt, Conversation::conversationSeq, null));
    }

    @Operation(
            summary = "Get a conversation",
            description =
                    "Returns the conversation with its turns. Sources and scope you can no longer view come back with available=false.")
    @GetMapping("/{conversationSeq}")
    public ResponseEntity<ApiResponse<AssistantConversationDetailResponse>> get(
            @PathVariable long conversationSeq, @AuthenticationPrincipal CustomUserDetails details) {
        return ApiResponse.success(AssistantConversationDetailResponse.from(
                assistantUseCase.service().get(details.getUserSeq(), conversationSeq)));
    }

    @Operation(summary = "Delete a conversation")
    @DeleteMapping("/{conversationSeq}")
    public ResponseEntity<ApiResponse<Void>> delete(
            @PathVariable long conversationSeq, @AuthenticationPrincipal CustomUserDetails details) {
        assistantUseCase.service().delete(details.getUserSeq(), conversationSeq);
        return ApiResponse.success();
    }
}
