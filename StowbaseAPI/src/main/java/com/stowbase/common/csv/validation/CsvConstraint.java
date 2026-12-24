package com.stowbase.common.csv.validation;

import com.stowbase.common.csv.exception.CsvException;

public interface CsvConstraint {
    void validate(String value) throws CsvException;
}
