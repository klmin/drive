package com.stowbase.drive.resource.converter;

import com.stowbase.drive.resource.enums.FileType;
import org.springframework.core.convert.converter.Converter;
import org.springframework.stereotype.Component;

@Component
public class FileTypeConverter implements Converter<String, FileType> {
    @Override
    public FileType convert(String source) {
        return FileType.from(source);
    }
}
