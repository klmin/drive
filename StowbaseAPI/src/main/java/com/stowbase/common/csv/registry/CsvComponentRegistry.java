package com.stowbase.common.csv.registry;

import com.stowbase.common.csv.model.CsvClassMeta;
import com.stowbase.common.csv.validation.CsvConstraint;
import com.stowbase.common.csv.validation.CsvNormalizer;
import com.stowbase.common.csv.validation.CsvTypeHandler;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class CsvComponentRegistry {

    private final CsvMetaRegistry csvMetaRegistry;
    private final CsvConstraintRegistry constraintRegistry;
    private final CsvNormalizerRegistry csvNormalizerRegistry;
    private final CsvTypeHandlerRegistry csvTypeHandlerRegistry;

    public CsvClassMeta metaOf(Class<?> clazz) {
        return csvMetaRegistry.get(clazz);
    }

    public CsvConstraint constraint(Class<? extends CsvConstraint> type) {
        return constraintRegistry.get(type);
    }

    public CsvNormalizer normalizer(Class<? extends CsvNormalizer> type) {
        return csvNormalizerRegistry.get(type);
    }

    public <T> CsvTypeHandler<T> typeHandler(Class<T> type) {
        return csvTypeHandlerRegistry.get(type);
    }
}
