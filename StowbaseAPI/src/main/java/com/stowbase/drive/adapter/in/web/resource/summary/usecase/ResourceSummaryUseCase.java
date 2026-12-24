package com.stowbase.drive.adapter.in.web.resource.summary.usecase;

import com.stowbase.common.exception.ApiRuntimeException;
import com.stowbase.common.util.MapStructUtil;
import com.stowbase.content.docai.exception.DocumentAiErrorCode;
import com.stowbase.content.docai.summary.DocumentSummaryService;
import com.stowbase.content.docai.summary.SummaryView;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

/** 파일 요약 — 서버에 LLM 이 설정되지 않았으면(빈 없음) 503 */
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
