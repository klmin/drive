package com.thinkfree.drive.global.observation;

import java.util.List;
import org.apache.catalina.Valve;
import org.apache.catalina.valves.AccessLogValve;
import org.springframework.boot.tomcat.servlet.TomcatServletWebServerFactory;
import org.springframework.boot.web.server.WebServerFactoryCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;

/** Boot 가 만든 액세스 로그 밸브를 토큰을 가리는 밸브로 바꾼다. 액세스 로그를 끄면 바꿀 밸브가 없어 아무것도 하지 않는다 */
@Configuration
public class AccessLogMaskingConfig {

    /** Boot 의 server.tomcat.* 적용(순서 0) 뒤 */
    @Bean
    @Order(Ordered.LOWEST_PRECEDENCE)
    public WebServerFactoryCustomizer<TomcatServletWebServerFactory> accessLogMaskingCustomizer() {
        return factory -> {
            List<Valve> valves = factory.getEngineValves().stream()
                    .map(valve ->
                            valve instanceof AccessLogValve accessLog ? MaskingAccessLogValve.from(accessLog) : valve)
                    .toList();
            factory.setEngineValves(valves);
        };
    }
}
