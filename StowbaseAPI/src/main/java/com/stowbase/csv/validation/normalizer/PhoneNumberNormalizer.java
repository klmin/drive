package com.stowbase.csv.validation.normalizer;

import com.stowbase.csv.validation.CsvNormalizer;
import org.springframework.stereotype.Component;

@Component
public class PhoneNumberNormalizer implements CsvNormalizer {
    @Override
    public String normalize(String value) {
        return value.replace("-", "");
    }
}
