package com.stowbase.content.adapter.in.web.assistant.usecase;

import com.stowbase.common.exception.ApiRuntimeException;
import com.stowbase.content.docai.assistant.AssistantService;
import com.stowbase.content.docai.exception.DocumentAiErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

/** AI 어시스턴트 — 서버에 LLM 이 설정되지 않았으면(빈 없음) 503 */
@Service
@RequiredArgsConstructor
public class AssistantUseCase {

    private final ObjectProvider<AssistantService> assistantService;

    public AssistantService service() {
        var service = assistantService.getIfAvailable();
        if (service == null) {
            throw ApiRuntimeException.type(DocumentAiErrorCode.DISABLED);
        }
        return service;
    }
}
