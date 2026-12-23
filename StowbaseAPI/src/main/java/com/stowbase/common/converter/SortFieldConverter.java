package com.stowbase.common.converter;

import com.stowbase.common.search.enums.SortField;
import org.springframework.core.convert.converter.Converter;
import org.springframework.stereotype.Component;

@Component
public class SortFieldConverter implements Converter<String, SortField> {
    @Override
    public SortField convert(String source) {
        return SortField.from(source);
    }
}
