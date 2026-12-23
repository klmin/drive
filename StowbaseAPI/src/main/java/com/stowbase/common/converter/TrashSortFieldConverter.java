package com.stowbase.common.converter;

import com.stowbase.trash.enums.TrashSortField;
import org.springframework.core.convert.converter.Converter;
import org.springframework.stereotype.Component;

@Component
public class TrashSortFieldConverter implements Converter<String, TrashSortField> {
    @Override
    public TrashSortField convert(String source) {
        return TrashSortField.from(source);
    }
}
