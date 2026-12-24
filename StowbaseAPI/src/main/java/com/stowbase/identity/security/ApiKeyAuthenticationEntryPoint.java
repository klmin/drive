package com.stowbase.identity.security;

import com.stowbase.common.filter.FilterResponseWriter;
import com.stowbase.identity.apikey.exception.ApiKeyErrorCode;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

@Slf4j
@Component
@RequiredArgsConstructor
public class ApiKeyAuthenticationEntryPoint implements AuthenticationEntryPoint {

    private final ObjectMapper objectMapper;

    @Override
    public void commence(
            HttpServletRequest request, HttpServletResponse response, AuthenticationException authException)
            throws IOException {
        log.info("{ ApiKeyAuthenticationEntryPoint } : Unauthorized access - {}", authException.getMessage());

        FilterResponseWriter.write(response, ApiKeyErrorCode.API_KEY_INVALID, objectMapper);
    }
}
