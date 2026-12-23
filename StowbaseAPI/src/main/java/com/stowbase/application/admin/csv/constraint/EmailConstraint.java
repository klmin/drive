package com.stowbase.application.admin.csv.constraint;

import com.stowbase.common.csv.exception.CsvErrorCode;
import com.stowbase.common.csv.exception.CsvException;
import com.stowbase.common.csv.validation.CsvConstraint;
import com.stowbase.user.validation.EmailValidator;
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
