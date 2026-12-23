package com.stowbase.common.csv.model;

import com.stowbase.common.csv.annotation.CsvField;
import java.lang.reflect.Field;

public record CsvFieldMeta(Field field, String key, int index, Class<?> type, CsvField csvField) {}
