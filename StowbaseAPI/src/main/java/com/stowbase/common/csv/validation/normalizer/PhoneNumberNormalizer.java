package com.stowbase.common.csv.validation.normalizer;

import com.stowbase.common.csv.validation.CsvNormalizer;
import org.springframework.stereotype.Component;

@Component
public class PhoneNumberNormalizer implements CsvNormalizer {
    @Override
    public String normalize(String value) {
        return value.replace("-", "");
    }
}
