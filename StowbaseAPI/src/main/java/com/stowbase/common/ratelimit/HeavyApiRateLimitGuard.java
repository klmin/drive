package com.stowbase.common.ratelimit;

import com.stowbase.common.security.TenantContext;
import com.stowbase.common.util.IpUtil;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.servlet.http.HttpServletRequest;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;
import org.springframework.stereotype.Component;

/**
 * 무거운 API 의 요청 수 제한 — docs/design/scaling-strategy.md §3-4 "무거운 API → 테넌트".
 * <ul>
 *   <li>전체 검색(목록 {@code st=ALL}) — 사용자 분당 {@code searchPerUser}</li>
 *   <li>zip 다운로드 링크 발급(폴더·여러 항목) — 사용자 분당 {@code zipDownloadPerUser}</li>
 *   <li>둘의 합계를 테넌트 하나 분당 {@code heavyApiPerTenant} — 한 테넌트가 서버를 독점하지 못하게</li>
 *   <li>zip 다운로드 토큰 하나는 분당 {@link #ZIP_TOKEN_USES} 번까지 — 링크 한 번 발급받아 같은 토큰으로 zip 을 대량으로 만들지 못하게</li>
 *   <li>SMTP 설정 테스트 발송 — 테넌트 분당 {@link #SMTP_TESTS} 번. 느린 SMTP 서버를 기다리는 요청 스레드가 쌓이지 않게</li>
 *   <li>버전 비교 — 사용자 분당 {@link #VERSION_COMPARES} 번. 파일 둘을 내려받아 본문을 새로 뽑는다</li>
 * </ul>
 * 익명(공유 링크) 세션은 모든 방문자가 같은 익명 계정이라 사용자 대신 IP(테넌트별)로 센다.
 * 사용자 한도를 먼저 센다 — 한 사용자가 넘긴 요청이 테넌트 토큰을 쓰지 않게.
 * 지표 {@code stowbase_rate_limit_rejected_total{rule}}.
 */
@Component
public class HeavyApiRateLimitGuard {

    static final Duration PERIOD = Duration.ofMinutes(1);
    /** 다운로드 토큰 하나의 분당 사용 횟수 — 브라우저는 한 번 받는다(재시도 여유 포함). 토큰 수명은 download.expire(기본 1분) */
    static final long ZIP_TOKEN_USES = 3;

    static final long SMTP_TESTS = 5;
    static final long VERSION_COMPARES = 20;

    private final RateLimiter rateLimiter;
    private final RateLimitProperty property;
    private final MeterRegistry meterRegistry;
    private final RateLimitRule searchPerUser;
    private final RateLimitRule searchPerIp;
    private final RateLimitRule zipPerUser;
    private final RateLimitRule zipPerIp;
    private final RateLimitRule zipPerToken;
    private final RateLimitRule perTenant;
    private final RateLimitRule smtpTestPerTenant;
    private final RateLimitRule versionComparePerUser;

    public HeavyApiRateLimitGuard(RateLimiter rateLimiter, RateLimitProperty property, MeterRegistry meterRegistry) {
        this.rateLimiter = rateLimiter;
        this.property = property;
        this.meterRegistry = meterRegistry;
        this.searchPerUser = new RateLimitRule("search-user", property.searchPerUser(), PERIOD);
        this.searchPerIp = new RateLimitRule("search-ip", property.searchPerUser(), PERIOD);
        this.zipPerUser = new RateLimitRule("zip-download-user", property.zipDownloadPerUser(), PERIOD);
        this.zipPerIp = new RateLimitRule("zip-download-ip", property.zipDownloadPerUser(), PERIOD);
        this.zipPerToken = new RateLimitRule("zip-download-token", ZIP_TOKEN_USES, PERIOD);
        this.perTenant = new RateLimitRule("heavy-tenant", property.heavyApiPerTenant(), PERIOD);
        this.smtpTestPerTenant = new RateLimitRule("smtp-test-tenant", SMTP_TESTS, PERIOD);
        this.versionComparePerUser = new RateLimitRule("version-compare-user", VERSION_COMPARES, PERIOD);
    }

    /**
     * 전체 검색(목록 {@code st=ALL}).
     * @param userSeq 로그인 사용자, 익명 세션이면 {@code null}(IP 기준)
     */
    public void checkSearch(Integer userSeq, HttpServletRequest request) {
        if (!property.enabled()) {
            return;
        }
        consumeUserOrIp(userSeq, request, searchPerUser, searchPerIp);
        consume(perTenant, tenantScope());
    }

    /**
     * zip 다운로드 링크 발급(폴더 하나·여러 항목). 실제 zip 은 링크(토큰)로 받을 때 만들어지므로 {@link #checkZipDownloadToken} 과 짝이다.
     * @param userSeq 로그인 사용자, 익명 세션이면 {@code null}(IP 기준)
     */
    public void checkZipDownloadLink(Integer userSeq, HttpServletRequest request) {
        if (!property.enabled()) {
            return;
        }
        consumeUserOrIp(userSeq, request, zipPerUser, zipPerIp);
        consume(perTenant, tenantScope());
    }

    /**
     * zip 다운로드 토큰 사용 — 서명·만료를 확인한 토큰만 넘긴다(아무 문자열로 버킷을 만들어 내지 못하게).
     * 키는 토큰 SHA-256 앞 16바이트 — 토큰 원문을 저장소에 남기지 않는다.
     */
    public void checkZipDownloadToken(String validatedToken) {
        if (!property.enabled()) {
            return;
        }
        consume(zipPerToken, sha256Prefix(validatedToken));
    }

    /** SMTP 설정 테스트 발송 */
    public void checkSmtpTest() {
        if (!property.enabled()) {
            return;
        }
        consume(smtpTestPerTenant, tenantScope());
    }

    /** 버전 비교 */
    public void checkVersionCompare(int userSeq) {
        if (!property.enabled()) {
            return;
        }
        consume(versionComparePerUser, String.valueOf(userSeq));
        consume(perTenant, tenantScope());
    }

    private void consumeUserOrIp(
            Integer userSeq, HttpServletRequest request, RateLimitRule perUser, RateLimitRule perIp) {
        if (userSeq != null) {
            // userSeq 는 전체에서 유일해 테넌트를 따로 넣지 않는다
            consume(perUser, String.valueOf(userSeq));
        } else {
            consume(perIp, tenantScope() + ":" + IpUtil.extractClientIp(request));
        }
    }

    private void consume(RateLimitRule rule, String key) {
        Duration wait = rateLimiter.tryConsume(key, rule);
        if (!wait.isZero()) {
            meterRegistry
                    .counter("stowbase.rate.limit.rejected", "rule", rule.name())
                    .increment();
            throw new RateLimitExceededException(rule.name(), wait);
        }
    }

    private static String tenantScope() {
        Integer tenantSeq = TenantContext.get();
        return tenantSeq == null ? "none" : String.valueOf(tenantSeq);
    }

    static String sha256Prefix(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest, 0, 16);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
