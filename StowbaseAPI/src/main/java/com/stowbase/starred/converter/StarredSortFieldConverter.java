package com.stowbase.starred.converter;

import com.stowbase.starred.enums.StarredSortField;
import org.springframework.core.convert.converter.Converter;
import org.springframework.stereotype.Component;

@Component
public class StarredSortFieldConverter implements Converter<String, StarredSortField> {
    @Override
    public StarredSortField convert(String source) {
        return StarredSortField.from(source);
    }
}
