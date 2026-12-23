package com.stowbase.common.csv.validation.converter;

import com.stowbase.common.csv.exception.CsvErrorCode;
import com.stowbase.common.csv.exception.CsvException;
import com.stowbase.common.csv.model.CsvFieldMeta;
import com.stowbase.common.csv.validation.CsvTypeHandler;
import com.stowbase.common.util.NumberUtils;
import org.springframework.stereotype.Component;

@Component
public class CsvIntegerTypeHandler implements CsvTypeHandler<Integer> {

    @Override
    public Integer convert(String value) {
        return NumberUtils.parseIntOrThrow(value, () -> CsvException.error(CsvErrorCode.INVALID_VALUE, value));
    }

    @Override
    public void validate(Integer value, CsvFieldMeta meta) {
        var min = meta.csvField().min();
        var max = meta.csvField().max();
        NumberUtils.requireRange(
                value, min, max, () -> CsvException.error(CsvErrorCode.INVALID_VALUE, value.toString()));
    }
}
