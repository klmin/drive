package com.stowbase.content.docai.label;

import com.stowbase.drive.resource.insight.DocumentTag;
import com.stowbase.drive.resource.insight.DocumentType;
import java.util.Set;

/**
 * 검색 필터.
 *
 * @param type 문서 종류. null 이면 조건 없음
 * @param tags 모두 붙은 문서만. 비면 조건 없음
 */
public record DocumentLabelFilter(DocumentLabelScope scope, DocumentType type, Set<DocumentTag> tags) {}
