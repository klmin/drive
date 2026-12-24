package com.stowbase.content.adapter.in.web.documentai.usecase;

import com.stowbase.common.exception.ApiRuntimeException;
import com.stowbase.content.docai.exception.DocumentAiErrorCode;
import com.stowbase.content.docai.qa.DocumentQaService;
import com.stowbase.content.docai.qa.QaAnswer;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

/** 드라이브에 묻기 — 서버에 LLM 이 설정되지 않았으면(빈 없음) 503 */
@Service
@RequiredArgsConstructor
public class DocumentQuestionUseCase {

    private final ObjectProvider<DocumentQaService> qaService;

    public QaAnswer ask(int requestUserSeq, Integer tenantSeq, String question) {
        var service = qaService.getIfAvailable();
        if (service == null) {
            throw ApiRuntimeException.type(DocumentAiErrorCode.DISABLED);
        }
        return service.ask(requestUserSeq, tenantSeq, question);
    }
}
