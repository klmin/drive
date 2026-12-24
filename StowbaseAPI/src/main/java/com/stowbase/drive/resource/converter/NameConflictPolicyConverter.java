package com.stowbase.drive.resource.converter;

import com.stowbase.drive.resource.enums.NameConflictPolicy;
import org.springframework.core.convert.converter.Converter;
import org.springframework.stereotype.Component;

@Component
public class NameConflictPolicyConverter implements Converter<String, NameConflictPolicy> {
    @Override
    public NameConflictPolicy convert(String source) {
        return NameConflictPolicy.from(source);
    }
}
