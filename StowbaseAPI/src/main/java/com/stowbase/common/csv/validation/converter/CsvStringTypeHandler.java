package com.stowbase.common.csv.validation.converter;

import com.stowbase.common.csv.exception.CsvErrorCode;
import com.stowbase.common.csv.exception.CsvException;
import com.stowbase.common.csv.model.CsvFieldMeta;
import com.stowbase.common.csv.validation.CsvTypeHandler;
import com.stowbase.common.util.StringUtil;
import org.springframework.stereotype.Component;

@Component
public class CsvStringTypeHandler implements CsvTypeHandler<String> {

    @Override
    public String convert(String value) {
        return value;
    }

    @Override
    public void validate(String value, CsvFieldMeta meta) {
        var min = meta.csvField().min();
        var max = meta.csvField().max();
        StringUtil.requireRange(value, min, max, () -> CsvException.error(CsvErrorCode.INVALID_VALUE, value));
    }
}
