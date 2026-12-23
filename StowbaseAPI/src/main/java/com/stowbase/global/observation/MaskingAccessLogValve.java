package com.thinkfree.drive.global.observation;

import java.io.CharArrayWriter;
import org.apache.catalina.valves.AccessLogValve;
import org.springframework.beans.BeanUtils;

/**
 * 한 줄을 파일에 쓰기 직전에 토큰 값을 가리는 Tomcat 액세스 로그.
 * <p>
 * 패턴({@code %r}·{@code %q}·{@code %{Referer}i} 등)이 아니라 완성된 줄을 가린다 — {@code DRIVE_WEB_LOG_PATTERN} 을 바꿔도,
 * 필터에 닿기 전에 끝난 요청(잘못된 요청 등)도 빠지지 않는다.
 */
class MaskingAccessLogValve extends AccessLogValve {

    /** {@code server.tomcat.accesslog.*} 로 설정된 밸브의 설정을 그대로 이어받는다 */
    static MaskingAccessLogValve from(AccessLogValve configured) {
        MaskingAccessLogValve valve = new MaskingAccessLogValve();
        BeanUtils.copyProperties(configured, valve);
        return valve;
    }

    @Override
    public void log(CharArrayWriter message) {
        CharArrayWriter masked = new CharArrayWriter(message.size());
        masked.append(SensitiveParameterMasker.mask(message.toString()));
        super.log(masked);
    }
}
