package com.thinkfree.drive.global.exception;

import lombok.Getter;

import java.util.LinkedHashMap;
import java.util.Map;

@Getter
public class ApiRuntimeException extends RuntimeException{
    private final ErrorCode code;
    /** 로그에만 남는 값 */
    private final Map<String, Object> context = new LinkedHashMap<>();
    /** 응답의 errors 로 나가는 값 — 화면이 오류를 설명하는 데 쓴다. 사용자에게 보여도 되는 것만 담는다 */
    private Object details;

    public ApiRuntimeException(ErrorCode code) {
        super(code.getMessage());
        this.code = code;
    }
    public ApiRuntimeException with(String key, Object value) {
        this.context.put(key, value);
        return this;
    }

    public ApiRuntimeException details(Object details) {
        this.details = details;
        return this;
    }

    public static ApiRuntimeException type(ErrorCode code) {
        return new ApiRuntimeException(code);
    }
}
