package com.stowbase.application.admin.csv.constraint;

import com.stowbase.csv.exception.CsvErrorCode;
import com.stowbase.csv.exception.CsvException;
import com.stowbase.csv.validation.CsvConstraint;
import com.stowbase.user.enums.CountryCode;
import org.springframework.stereotype.Component;

@Component
public class CountryCodeConstraint implements CsvConstraint {

    @Override
    public void validate(String value) throws CsvException {
        var countryCode = CountryCode.fromCode(value);
        if (countryCode == null) {
            throw CsvException.error(CsvErrorCode.INVALID_VALUE, value);
        }
    }
}
