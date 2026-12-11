package com.thinkfree.drive.docai.search;

import com.thinkfree.drive.docai.config.DocumentAiProperty;
import com.thinkfree.drive.docai.index.FileMatch;
import com.thinkfree.drive.docai.index.SearchIndex;
import com.thinkfree.drive.docai.index.SearchScope;
import com.thinkfree.drive.docai.repository.DocumentRepository;
import com.thinkfree.drive.docai.tenant.DocumentAiTenantPolicy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 전체 검색의 본문 매치(설계 Phase 4) — 기존 검색(DB, 이름 LIKE)에 "본문이 맞은 파일" 을 더한다.
 * <p>
 * 여기서는 후보 파일과 하이라이트만 만든다. 목록·필터·정렬·커서·권한은 기존 검색 쿼리가 그대로 맡는다
 * (후보를 {@code 이름 LIKE OR resource_seq IN (후보)} 로 넘기므로 PG 권한을 다시 통과한다).
 * 색인이 죽어도 검색은 살아 있어야 하므로 실패하면 빈 결과(이름 검색만)로 내려간다.
 */
@Slf4j
@RequiredArgsConstructor
public class DocumentContentSearchService {

    private final DocumentRepository documentRepository;
    private final SearchIndex searchIndex;
    private final DocumentAiTenantPolicy tenantPolicy;
    private final DocumentAiProperty.Search property;

    /** 본문이 맞은 파일 → 하이라이트(없으면 null). 점수 순. 꺼져 있거나 검색어가 없으면 빈 맵 */
    public Map<Long, String> search(int requestUserSeq, String keyword) {
        if (!property.enabled() || keyword == null || keyword.isBlank()) {
            return Map.of();
        }
        Integer tenantSeq = documentRepository.findTenantSeq(requestUserSeq);
        if (!tenantPolicy.isEnabled(tenantSeq)) {
            return Map.of();
        }
        try {
            var scope = new SearchScope(tenantSeq, requestUserSeq, documentRepository.findSharedRoots(requestUserSeq));
            Map<Long, String> matches = new LinkedHashMap<>();
            for (FileMatch match : searchIndex.matchFiles(keyword.strip(), scope, property.maxFiles())) {
                matches.put(match.resourceSeq(), match.highlight());
            }
            return matches;
        } catch (RuntimeException e) {
            log.warn("[DocumentContentSearch] content search failed, falling back to name search userSeq={}", requestUserSeq, e);
            return Map.of();
        }
    }
}
