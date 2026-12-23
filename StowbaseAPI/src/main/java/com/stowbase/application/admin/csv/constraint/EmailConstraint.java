package com.stowbase.application.admin.csv.constraint;

import com.stowbase.common.validation.EmailValidator;
import com.stowbase.csv.exception.CsvErrorCode;
import com.stowbase.csv.exception.CsvException;
import com.stowbase.csv.validation.CsvConstraint;
import org.springframework.stereotype.Component;

@Component
public class EmailConstraint implements CsvConstraint {
    @Override
    public void validate(String value) throws CsvException {
        var result = EmailValidator.isValid(value);
        if (!result) {
            throw CsvException.error(CsvErrorCode.INVALID_VALUE, value);
        }
    }
}
