package com.stowbase.common;

import java.util.Map;
import org.springframework.boot.EnvironmentPostProcessor;
import org.springframework.boot.SpringApplication;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;
import org.testcontainers.containers.GenericContainer;

/**
 * 테스트용 Redis 컨테이너 — Redis 는 필수 구성요소라 스프링 컨텍스트를 띄우는 테스트도 닿을 수 있는 Redis 가 있어야 한다.
 * 없으면 요청마다 연결 시도·타임아웃으로 느려지고, 장애 시 동작으로만 돌아 실제 경로를 시험하지 못한다.
 * <p>
 * {@code stowbase.test.redis-container.enabled=true}(application-test.yml) 이면 JVM 당 하나를 띄우고 {@code spring.data.redis.host·port} 를 덮어쓴다.
 * 개발자 PC 의 Redis 를 건드리지 않는다. 종료는 Testcontainers Ryuk 가 맡는다.
 * 등록: src/test/resources/META-INF/spring.factories (테스트 클래스패스에만 있다).
 */
public class TestRedisContainer implements EnvironmentPostProcessor, Ordered {

    /** 운영 권장과 같게 noeviction — RedisConnectionMonitor 가 기동 때 확인한다 */
    public static final String IMAGE = "redis:7.4-alpine";

    public static final int PORT = 6379;

    static final String ENABLED = "stowbase.test.redis-container.enabled";
    static final String SOURCE_NAME = "testRedisContainer";

    private static GenericContainer<?> shared;

    /** JVM 공용 컨테이너 — 처음 부를 때 띄운다 */
    @SuppressWarnings("resource")
    public static synchronized GenericContainer<?> shared() {
        if (shared == null) {
            GenericContainer<?> container = new GenericContainer<>(IMAGE)
                    .withCommand("redis-server", "--maxmemory-policy", "noeviction")
                    .withExposedPorts(PORT);
            container.start();
            shared = container;
        }
        return shared;
    }

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        if (!environment.getProperty(ENABLED, Boolean.class, false)
                || environment.getPropertySources().contains(SOURCE_NAME)) {
            return;
        }
        GenericContainer<?> container = shared();
        environment
                .getPropertySources()
                .addFirst(new MapPropertySource(
                        SOURCE_NAME,
                        Map.of(
                                "spring.data.redis.host", container.getHost(),
                                "spring.data.redis.port", container.getMappedPort(PORT))));
    }

    /** 설정 파일(ConfigData)을 읽은 뒤에 돌아야 프로필별 값을 볼 수 있다 */
    @Override
    public int getOrder() {
        return Ordered.LOWEST_PRECEDENCE;
    }
}
