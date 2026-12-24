package com.stowbase.drive.upload.filter;

import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import tools.jackson.databind.ObjectMapper;

/** 다른 전역 필터와의 순서는 {@code identity.security.filter.GlobalFilterConfig} 와 맞춘다 */
@Configuration
public class UploadFilterConfig {

    /**
     * 업로드 본문 동시 상한 — 테넌트 판별(경로 접두 제거) 뒤, 시큐리티(인증 DB 조회)·multipart 파싱 전.
     * 상한은 WAS 마다 따로다(전체 = 상한 × WAS 대수).
     */
    @Bean
    public FilterRegistrationBean<UploadConcurrencyLimitFilter> uploadConcurrencyLimitFilterRegistration(
            @Value("${stowbase.upload.max-concurrent-bodies:50}") int maxConcurrentBodies,
            ObjectMapper objectMapper,
            MeterRegistry meterRegistry) {
        FilterRegistrationBean<UploadConcurrencyLimitFilter> registration = new FilterRegistrationBean<>(
                new UploadConcurrencyLimitFilter(maxConcurrentBodies, objectMapper, meterRegistry));
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE + 20);
        return registration;
    }
}
