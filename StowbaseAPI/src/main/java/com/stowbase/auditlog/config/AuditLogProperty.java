package com.stowbase.auditlog.config;

import java.time.Duration;
import java.time.temporal.ChronoUnit;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.boot.convert.DurationUnit;
import org.springframework.util.Assert;

/**
 * DB 에 저장한 감사 로그({@code stowbase.audit-log.*})
 *
 * @param retention 보관 기간. 단위를 빼면 일. 지운 기록은 되살릴 수 없으므로 하루보다 짧은 값(0·음수 포함)은 설정 실수로 보고 기동을 막는다
 */
@ConfigurationProperties("stowbase.audit-log")
public record AuditLogProperty(
        @DefaultValue("365d") @DurationUnit(ChronoUnit.DAYS) Duration retention) {

    public AuditLogProperty {
        Assert.isTrue(
                retention != null && retention.compareTo(Duration.ofDays(1)) >= 0,
                () -> "stowbase.audit-log.retention 은 1일 이상이어야 합니다: " + retention);
    }
}
