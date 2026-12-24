package com.stowbase.content.adapter.in.web.documentai.controller;

import com.stowbase.common.response.ApiResponse;
import com.stowbase.content.adapter.in.web.documentai.request.DocumentQuestionRequest;
import com.stowbase.content.adapter.in.web.documentai.response.DocumentAnswerResponse;
import com.stowbase.content.adapter.in.web.documentai.usecase.DocumentQuestionUseCase;
import com.stowbase.identity.security.CustomUserDetails;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 드라이브에 묻기 — 근거는 요청자가 지금 볼 수 있는 파일(내 파일, 보기 권한으로 공유받은 파일·폴더 하위)에서만 찾는다.
 * 근거 본문이 외부 AI API 로 나가므로 테넌트가 켠 경우에만 동작한다.
 */
@RequiredArgsConstructor
@RestController
@RequestMapping("/api/v1/document-ai/questions")
@Tag(name = "AI Q&A")
public class DocumentQuestionController {

    private final DocumentQuestionUseCase documentQuestionUseCase;

    @Operation(
            summary = "Ask a question about your files",
            description =
                    "Finds relevant passages in files the user can view (own files and files shared with view permission) with hybrid search, "
                            + "then answers from those passages only, citing them as [n].")
    @PostMapping
    public ResponseEntity<ApiResponse<DocumentAnswerResponse>> ask(
            @RequestBody DocumentQuestionRequest request, @AuthenticationPrincipal CustomUserDetails details) {
        return ApiResponse.success(DocumentAnswerResponse.from(
                documentQuestionUseCase.ask(details.getUserSeq(), details.getTenantSeq(), request.question())));
    }
}
