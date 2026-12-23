package com.thinkfree.drive.docai.source;

import com.thinkfree.drive.global.exception.ApiRuntimeException;
import com.thinkfree.drive.docai.exception.DocumentAiErrorCode;
import com.thinkfree.drive.docai.tenant.DocumentAiTenantPolicy;
import com.thinkfree.drive.resource.exception.ResourceErrorCode;
import lombok.RequiredArgsConstructor;

/**
 * 화면 요청(요약·유사 문서)의 대상 파일 — 휴지통 밖의 파일이고 테넌트가 문서 AI 를 켰어야 한다.
 * 권한(보기)은 컨트롤러가 이미 확인했다. userSeq 는 파일이 있는 드라이브 소유자(공유받은 파일이면 공유한 사람).
 */
@RequiredArgsConstructor
public class LiveFileFinder {

    private final DocumentSourceReader sourceReader;
    private final DocumentAiTenantPolicy tenantPolicy;

    public DocumentSource require(int userSeq, long resourceSeq) {
        DocumentSource source = sourceReader.find(userSeq, resourceSeq)
                                            .filter(s -> !s.deleted())
                                            .orElseThrow(() -> ApiRuntimeException.type(ResourceErrorCode.NOT_FOUND));
        if (!source.isFile() || source.storageKey() == null) {
            throw ApiRuntimeException.type(DocumentAiErrorCode.NOT_FILE);
        }
        if (!tenantPolicy.isEnabled(source.tenantSeq())) {
            throw ApiRuntimeException.type(DocumentAiErrorCode.TENANT_DISABLED);
        }
        return source;
    }
}
