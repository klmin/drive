package com.thinkfree.drive.api.v1.resource.summary.usecase;

import com.thinkfree.drive.docai.exception.DocumentAiErrorCode;
import com.thinkfree.drive.docai.summary.DocumentSummaryService;
import com.thinkfree.drive.docai.summary.SummaryView;
import com.thinkfree.drive.global.exception.ApiRuntimeException;
import com.thinkfree.drive.util.MapStructUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

/** 파일 요약 — 문서 AI 가 서버에서 꺼져 있으면(빈 없음) 503 */
@Service
@RequiredArgsConstructor
public class ResourceSummaryUseCase {

    private final ObjectProvider<DocumentSummaryService> summaryService;

    public SummaryView find(long resourceSeq, Integer sharedByUserSeq, int requestUserSeq) {
        return service().find(MapStructUtil.resolveUserSeq(sharedByUserSeq, requestUserSeq), resourceSeq);
    }

    public SummaryView generate(long resourceSeq, Integer sharedByUserSeq, int requestUserSeq) {
        return service()
                .generate(MapStructUtil.resolveUserSeq(sharedByUserSeq, requestUserSeq), resourceSeq, requestUserSeq);
    }

    private DocumentSummaryService service() {
        var service = summaryService.getIfAvailable();
        if (service == null) {
            throw ApiRuntimeException.type(DocumentAiErrorCode.DISABLED);
        }
        return service;
    }
}
