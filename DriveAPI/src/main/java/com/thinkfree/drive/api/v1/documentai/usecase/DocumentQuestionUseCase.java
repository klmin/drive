package com.thinkfree.drive.api.v1.documentai.usecase;

import com.thinkfree.drive.docai.exception.DocumentAiErrorCode;
import com.thinkfree.drive.docai.qa.DocumentQaService;
import com.thinkfree.drive.docai.qa.QaAnswer;
import com.thinkfree.drive.global.exception.ApiRuntimeException;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

/** 드라이브에 묻기 — 문서 AI 가 서버에서 꺼져 있으면(빈 없음) 503 */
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
