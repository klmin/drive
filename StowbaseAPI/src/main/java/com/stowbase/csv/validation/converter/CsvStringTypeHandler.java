package com.stowbase.csv.validation.converter;

import com.stowbase.csv.exception.CsvErrorCode;
import com.stowbase.csv.exception.CsvException;
import com.stowbase.csv.model.CsvFieldMeta;
import com.stowbase.csv.validation.CsvTypeHandler;
import com.stowbase.util.StringUtil;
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