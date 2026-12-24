package com.stowbase.drive.trash.converter;

import com.stowbase.drive.trash.enums.TrashSortField;
import org.springframework.core.convert.converter.Converter;
import org.springframework.stereotype.Component;

@Component
public class TrashSortFieldConverter implements Converter<String, TrashSortField> {
    @Override
    public TrashSortField convert(String source) {
        return TrashSortField.from(source);
    }
}
