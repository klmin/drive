package com.stowbase.platform.license.properties;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * 라이선스 검사 스위치 — 라이선스를 파는 설치처만 켠다.
 *
 * <p>끄면 라이선스로 막거나 표시하는 것이 모두 없다: 로그인 차단, 시트 수 제한, 워터마크, 관리자 배너, 서버가 스스로 하는 온라인 인증(기동·매일).
 * 화이트라벨은 누구나 쓴다. 등록된 라이선스는 지우지 않으므로 다시 켜면 그대로 적용된다.
 * 로그인 차단은 프론트가 {@code GET /api/v1/config/license-status} 응답만 보고 한다(백엔드는 로그인·요청을 막지 않는다).
 *
 * @param enforcementEnabled 라이선스 검사. 기본 false
 */
@ConfigurationProperties("stowbase.license")
public record LicenseEnforcementProperty(
        @DefaultValue("false") boolean enforcementEnabled) {}
