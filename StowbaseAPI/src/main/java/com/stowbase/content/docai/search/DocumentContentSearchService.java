package com.stowbase.content.docai.search;

import com.stowbase.content.docai.config.DocumentAiProperty;
import com.stowbase.content.docai.index.FileMatch;
import com.stowbase.content.docai.index.SearchIndex;
import com.stowbase.content.docai.index.SearchScope;
import com.stowbase.content.docai.qa.DocumentAccessGuard;
import com.stowbase.content.docai.repository.DocumentRepository;
import com.stowbase.content.docai.tenant.DocumentAiTenantPolicy;
import com.stowbase.drive.partition.PartitionKey;
import java.util.LinkedHashMap;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 전체 검색의 본문 매치(설계 Phase 4) — 기존 검색(DB, 이름 LIKE)에 "본문이 맞은 파일" 을 더한다.
 * <p>
 * 여기서는 볼 수 있는 후보 파일과 하이라이트만 만든다. 목록·필터·정렬·커서는 기존 검색 쿼리가 그대로 맡는다
 * (후보를 {@code 이름 LIKE OR resource_seq IN (후보)} 로 넘긴다. 이 쿼리는 공유 폴더 안에서 보기를 막은 파일을 거르지 않는다).
 * 색인이 죽어도 검색은 살아 있어야 하므로 실패하면 빈 결과(이름 검색만)로 내려간다.
 */
@Slf4j
@RequiredArgsConstructor
public class DocumentContentSearchService {

    private final DocumentRepository documentRepository;
    private final SearchIndex searchIndex;
    private final DocumentAccessGuard accessGuard;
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
            var files = searchIndex.matchFiles(keyword.strip(), scope, property.maxFiles());
            // 색인 필터는 공유 루트까지만 본다 — 그 아래에서 보기를 막은 파일은 PG 권한으로 다시 거른다(Q&A·유사 문서와 같은 규칙)
            var viewable = accessGuard.viewable(
                    requestUserSeq,
                    files.stream().map(DocumentContentSearchService::key).toList());
            Map<Long, String> matches = new LinkedHashMap<>();
            files.stream()
                    .filter(file -> viewable.contains(key(file)))
                    .forEach(file -> matches.put(file.resourceSeq(), file.highlight()));
            return matches;
        } catch (RuntimeException e) {
            log.warn(
                    "[DocumentContentSearch] content search failed, falling back to name search userSeq={}",
                    requestUserSeq,
                    e);
            return Map.of();
        }
    }

    private static PartitionKey key(FileMatch file) {
        return new PartitionKey(file.driveUserSeq(), file.resourceSeq());
    }
}
