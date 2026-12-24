package com.stowbase.drive.upload.filter;

import static org.assertj.core.api.Assertions.assertThat;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.core.Ordered;
import tools.jackson.databind.ObjectMapper;

@DisplayName("업로드 동시 상한 필터 등록")
class UploadFilterConfigTest {

    @Test
    @DisplayName("테넌트 판별(+10) 뒤, 시큐리티 체인 앞에서 돈다")
    void order() {
        FilterRegistrationBean<UploadConcurrencyLimitFilter> registration = new UploadFilterConfig()
                .uploadConcurrencyLimitFilterRegistration(1, new ObjectMapper(), new SimpleMeterRegistry());

        assertThat(registration.getOrder()).isEqualTo(Ordered.HIGHEST_PRECEDENCE + 20);
    }
}
