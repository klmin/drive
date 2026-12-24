package com.stowbase.drive.adapter.in.web.resource.similar.usecase;

import com.stowbase.common.exception.ApiRuntimeException;
import com.stowbase.common.util.MapStructUtil;
import com.stowbase.content.docai.exception.DocumentAiErrorCode;
import com.stowbase.content.docai.similar.DocumentSimilarityService;
import com.stowbase.content.docai.similar.SimilarView;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

/** 유사 문서 — 서버에 LLM 이 설정되지 않았으면(빈 없음) 503 */
@Service
@RequiredArgsConstructor
public class ResourceSimilarUseCase {

    private final ObjectProvider<DocumentSimilarityService> similarityService;

    public SimilarView find(long resourceSeq, Integer sharedByUserSeq, int requestUserSeq) {
        var service = similarityService.getIfAvailable();
        if (service == null) {
            throw ApiRuntimeException.type(DocumentAiErrorCode.DISABLED);
        }
        return service.find(MapStructUtil.resolveUserSeq(sharedByUserSeq, requestUserSeq), resourceSeq, requestUserSeq);
    }
}
