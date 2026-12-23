package com.stowbase.share.target.enums;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.stowbase.common.search.support.SortFieldHolder;
import java.util.function.Function;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public enum ShareTargetSortField {
    NAME("resource_name", SortFieldHolder::getResourceName),
    SIZE("size_byte", SortFieldHolder::getSizeCursorValue),
    UPDATE("update_date", SortFieldHolder::getUpdateDate),
    OPEN("update_date", SortFieldHolder::getRecentUpdateDate),
    SHARE("share_date", SortFieldHolder::getShareDate),
    ;

    private final String column;
    private final Function<SortFieldHolder, Comparable<?>> extractor;

    @JsonCreator
    public static ShareTargetSortField from(String value) {
        return value == null ? null : valueOf(value.toUpperCase());
    }
}
