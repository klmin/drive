package com.stowbase.common.csv.validation.converter;

import com.stowbase.common.csv.exception.CsvErrorCode;
import com.stowbase.common.csv.exception.CsvException;
import com.stowbase.common.csv.model.CsvFieldMeta;
import com.stowbase.common.csv.validation.CsvTypeHandler;
import com.stowbase.common.util.NumberUtils;
import org.springframework.stereotype.Component;

@Component
public class CsvLongTypeHandler implements CsvTypeHandler<Long> {

    @Override
    public Long convert(String value) {
        return NumberUtils.parseLongOrThrow(value, () -> CsvException.error(CsvErrorCode.INVALID_VALUE, value));
    }

    @Override
    public void validate(Long value, CsvFieldMeta meta) {
        var min = meta.csvField().min();
        var max = meta.csvField().max();
        NumberUtils.requireRange(
                value, min, max, () -> CsvException.error(CsvErrorCode.INVALID_VALUE, value.toString()));
    }
}
