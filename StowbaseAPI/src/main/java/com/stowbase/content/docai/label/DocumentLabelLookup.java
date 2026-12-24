package com.stowbase.content.docai.label;

import com.stowbase.common.security.TenantContext;
import com.stowbase.content.docai.config.DocumentAiProperty;
import com.stowbase.content.docai.tenant.DocumentAiTenantPolicy;
import com.stowbase.content.malware.guard.MalwarePolicy;
import com.stowbase.drive.partition.PartitionKey;
import com.stowbase.drive.resource.insight.DocumentLabels;
import com.stowbase.drive.resource.insight.DocumentTag;
import com.stowbase.drive.resource.insight.DocumentType;
import java.util.Collection;
import java.util.Optional;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** 상세 표시와 검색 필터가 쓰는 분류 — 요청 테넌트가 문서 AI 를 쓰지 않으면(제공자 없음·꺼짐) 아무것도 보이지 않는다 */
@Component
@RequiredArgsConstructor
public class DocumentLabelLookup {

    private final DocumentAiProperty property;
    private final DocumentAiTenantPolicy tenantPolicy;
    private final MalwarePolicy malwarePolicy;
    private final DocumentLabelRepository repository;

    public Optional<DocumentLabels> current(PartitionKey file) {
        return scope().flatMap(scope -> repository.findCurrent(file, scope));
    }

    /** @return 분류를 쓸 수 없는 테넌트면 빈 값 — 조건을 빼지 말고 결과 없음으로 답한다 */
    public Optional<DocumentLabelFilter> filter(DocumentType type, Set<DocumentTag> tags) {
        return scope().map(scope -> new DocumentLabelFilter(scope, type, tags));
    }

    /** 분류를 기다리는 파일 — 분류하지 않는 서버(제공자 없음)면 비어 있다 */
    public Set<Long> unlabelled(int userSeq, Collection<Long> resourceSeqs) {
        return property.embedding().isConfigured() ? repository.findUnlabelled(userSeq, resourceSeqs) : Set.of();
    }

    private Optional<DocumentLabelScope> scope() {
        Integer tenantSeq = TenantContext.get();
        if (tenantSeq == null || !property.embedding().isConfigured() || !tenantPolicy.isEnabled(tenantSeq)) {
            return Optional.empty();
        }
        return Optional.of(new DocumentLabelScope(tenantSeq, malwarePolicy.blocksUnscannedOfTenant(tenantSeq)));
    }
}
