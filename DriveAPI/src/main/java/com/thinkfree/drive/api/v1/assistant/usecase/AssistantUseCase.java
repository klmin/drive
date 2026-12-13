package com.thinkfree.drive.api.v1.assistant.usecase;

import com.thinkfree.drive.docai.assistant.AssistantService;
import com.thinkfree.drive.docai.exception.DocumentAiErrorCode;
import com.thinkfree.drive.global.exception.ApiRuntimeException;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

/** AI 어시스턴트 — 문서 AI 가 서버에서 꺼져 있으면(빈 없음) 503 */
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
