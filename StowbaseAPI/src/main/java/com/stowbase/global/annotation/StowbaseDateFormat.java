package com.stowbase.global.annotation;

import com.fasterxml.jackson.annotation.JacksonAnnotationsInside;
import com.fasterxml.jackson.annotation.JsonFormat;
import com.stowbase.constants.StowbaseConstants;

import java.lang.annotation.*;

@Documented
@JacksonAnnotationsInside
@Target({ ElementType.FIELD, ElementType.METHOD, ElementType.ANNOTATION_TYPE })
@Retention(RetentionPolicy.RUNTIME)
@JsonFormat(pattern = StowbaseConstants.YYYY_MM_DD)
public @interface StowbaseDateFormat {
}
