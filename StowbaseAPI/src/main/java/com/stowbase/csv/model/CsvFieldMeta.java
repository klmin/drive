package com.stowbase.csv.model;

import com.stowbase.csv.annotation.CsvField;

import java.lang.reflect.Field;

public record CsvFieldMeta
(
    Field field,
    String key,
    int index,
    Class<?> type,
    CsvField csvField
)
{
}
