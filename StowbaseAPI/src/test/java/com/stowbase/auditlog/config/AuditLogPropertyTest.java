package com.stowbase.auditlog.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.context.properties.bind.BindException;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;

class AuditLogPropertyTest {

    @ParameterizedTest
    @CsvSource({"730, 730", "730d, 730", "48h, 2"})
    void 단위를_빼면_일로_읽는다(String value, int days) {
        assertThat(bind(Map.of("stowbase.audit-log.retention", value)).retention())
                .isEqualTo(Duration.ofDays(days));
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1", "730ms", "23h"})
    void 하루보다_짧으면_기동을_막는다(String value) {
        assertThatThrownBy(() -> bind(Map.of("stowbase.audit-log.retention", value)))
                .isInstanceOf(BindException.class)
                .hasRootCauseInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void 정하지_않으면_1년이다() {
        assertThat(bind(Map.of()).retention()).isEqualTo(Duration.ofDays(365));
    }

    private static AuditLogProperty bind(Map<String, String> properties) {
        return new Binder(new MapConfigurationPropertySource(properties))
                .bindOrCreate("stowbase.audit-log", AuditLogProperty.class);
    }
}
