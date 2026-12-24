package com.stowbase.identity.security;

import com.stowbase.common.exception.GlobalErrorCode;
import com.stowbase.common.filter.FilterResponseWriter;
import com.stowbase.common.util.LogSafe;
import com.stowbase.identity.auth.exception.AuthErrorCode;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

@Slf4j
@Component
@RequiredArgsConstructor
public class JwtAccessDeniedHandler implements AccessDeniedHandler {

    private final ObjectMapper objectMapper;

    @Override
    public void handle(
            HttpServletRequest request, HttpServletResponse response, AccessDeniedException accessDeniedException)
            throws IOException {

        String uri = request.getRequestURI();
        log.info("[JwtAccessDeniedHandler] Access denied for URI: {}", LogSafe.of(uri));

        // 익명 계정의 거부는 기존 AnonymousAccessFilter 응답(REQUEST_006) 그대로 — 프론트가 이 코드로 공유 오류 페이지로 보낸다
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof CustomUserDetails details && details.isAnonymous()) {
            FilterResponseWriter.write(response, GlobalErrorCode.INVALID_USER, objectMapper);
            return;
        }

        FilterResponseWriter.write(response, AuthErrorCode.ACCESS_DENIED, objectMapper);
    }
}
