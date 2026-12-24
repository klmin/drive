package com.stowbase.identity.application.admin.csv.constraint;

import com.stowbase.common.csv.exception.CsvErrorCode;
import com.stowbase.common.csv.exception.CsvException;
import com.stowbase.common.csv.validation.CsvConstraint;
import com.stowbase.identity.user.enums.CountryCode;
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
