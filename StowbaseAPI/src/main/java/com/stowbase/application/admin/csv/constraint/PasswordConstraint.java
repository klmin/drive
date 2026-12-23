package com.stowbase.application.admin.csv.constraint;

import com.stowbase.csv.exception.CsvErrorCode;
import com.stowbase.csv.exception.CsvException;
import com.stowbase.csv.validation.CsvConstraint;
import com.stowbase.user.entity.Password;
import org.springframework.stereotype.Component;

@Component
public class PasswordConstraint implements CsvConstraint {
    @Override
    public void validate(String value) throws CsvException {
        var result = Password.isNotValidPattern(value);
        if (result) {
            throw CsvException.error(CsvErrorCode.INVALID_VALUE, value);
        }
    }
}
