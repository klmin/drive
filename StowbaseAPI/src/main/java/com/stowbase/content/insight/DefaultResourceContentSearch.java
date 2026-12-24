package com.stowbase.content.insight;

import com.stowbase.content.docai.label.DocumentLabelJooq;
import com.stowbase.content.docai.label.DocumentLabelLookup;
import com.stowbase.content.docai.search.DocumentContentSearchService;
import com.stowbase.drive.resource.insight.DocumentTag;
import com.stowbase.drive.resource.insight.DocumentType;
import com.stowbase.drive.resource.insight.LabelCondition;
import com.stowbase.drive.resource.insight.ResourceContentSearch;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
class DefaultResourceContentSearch implements ResourceContentSearch {

    private final DocumentContentSearchService contentSearchService;
    private final DocumentLabelLookup documentLabelLookup;

    @Override
    public Map<Long, String> matchContent(int requestUserSeq, String keyword) {
        return contentSearchService.search(requestUserSeq, keyword);
    }

    @Override
    public Optional<LabelCondition> labelCondition(DocumentType type, Set<DocumentTag> tags) {
        return documentLabelLookup
                .filter(type, tags)
                .map(filter -> (userSeq, resourceSeq) -> DocumentLabelJooq.matches(filter, userSeq, resourceSeq));
    }
}
