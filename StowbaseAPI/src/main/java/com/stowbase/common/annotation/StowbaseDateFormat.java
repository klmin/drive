package com.stowbase.common.annotation;

import com.fasterxml.jackson.annotation.JacksonAnnotationsInside;
import com.fasterxml.jackson.annotation.JsonFormat;
import com.stowbase.common.constants.StowbaseConstants;
import java.lang.annotation.*;

@Documented
@JacksonAnnotationsInside
@Target({ElementType.FIELD, ElementType.METHOD, ElementType.ANNOTATION_TYPE})
@Retention(RetentionPolicy.RUNTIME)
@JsonFormat(pattern = StowbaseConstants.YYYY_MM_DD)
public @interface StowbaseDateFormat {}
