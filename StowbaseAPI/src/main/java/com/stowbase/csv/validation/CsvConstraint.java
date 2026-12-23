package com.stowbase.csv.validation;

import com.stowbase.csv.exception.CsvException;

public interface CsvConstraint {
     void validate(String value) throws CsvException;
}
