package com.stowbase.drive.weboffice.exception;

import io.swagger.v3.oas.annotations.Hidden;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** 모든 예외를 받는 ApiGlobalExceptionHandler 보다 먼저 본다 */
@Slf4j
@Hidden
@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
public class WebOfficeExceptionHandler {

    @ExceptionHandler(WebOfficeException.class)
    public ResponseEntity<String> handleWebOfficeException(WebOfficeException e) {
        log.error("# webOfficeException : ", e);
        return ResponseEntity.status(e.getStatus()).body(e.getMessage());
    }
}
