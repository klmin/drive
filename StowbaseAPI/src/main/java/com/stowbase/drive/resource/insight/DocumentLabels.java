package com.stowbase.drive.resource.insight;

import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;
import org.apache.commons.lang3.EnumUtils;

/**
 * 한 문서의 분류 — 목록(enum)에 있는 값만 담긴다.
 *
 * @param type 문서 종류. 고르지 못했으면 null
 */
public record DocumentLabels(DocumentType type, List<DocumentTag> tags) {

    public static final int MAX_TAGS = 3;

    public static final DocumentLabels EMPTY = new DocumentLabels(null, List.of());

    /** 밖에서 온 이름(모델 출력·DB)을 읽는다 — 목록에 없는 이름은 버리고, 태그는 중복 없이 앞의 {@link #MAX_TAGS}개만 */
    public static DocumentLabels of(String type, Collection<String> tags) {
        return new DocumentLabels(
                EnumUtils.getEnum(DocumentType.class, type),
                (tags == null ? Stream.<String>empty() : tags.stream())
                        .map(tag -> EnumUtils.getEnum(DocumentTag.class, tag))
                        .filter(Objects::nonNull)
                        .distinct()
                        .limit(MAX_TAGS)
                        .toList());
    }

    public boolean isEmpty() {
        return type == null && tags.isEmpty();
    }
}
