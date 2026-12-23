package com.stowbase.common.filter;

import com.stowbase.common.exception.ApiExceptionResponse;
import com.stowbase.common.exception.ErrorCode;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.springframework.http.MediaType;
import tools.jackson.databind.ObjectMapper;

@NoArgsConstructor(access = AccessLevel.PRIVATE)
public class FilterResponseWriter {

    public static void write(HttpServletResponse response, ErrorCode errorCode, ObjectMapper objectMapper)
            throws IOException {
        ApiExceptionResponse body = ApiExceptionResponse.of(errorCode);
        response.setStatus(errorCode.getStatus().value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.getWriter().write(objectMapper.writeValueAsString(body));
    }
}
