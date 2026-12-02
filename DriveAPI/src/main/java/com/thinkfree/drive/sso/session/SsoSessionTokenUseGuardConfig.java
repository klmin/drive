package com.thinkfree.drive.sso.session;

import com.thinkfree.drive.global.redis.ConditionalOnDriveRedis;
import com.thinkfree.drive.global.redis.DriveRedisProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.core.StringRedisTemplate;

/** Redis 를 쓰면 서버 여러 대가 같이 보는 Redis 표시, 아니면 서버 안 표시 */
@Configuration(proxyBeanMethods = false)
public class SsoSessionTokenUseGuardConfig {

    @Bean
    @ConditionalOnDriveRedis
    SsoSessionTokenUseGuard redisSsoSessionTokenUseGuard(StringRedisTemplate redis, DriveRedisProperty property) {
        return new RedisSsoSessionTokenUseGuard(redis, property, new LocalSsoSessionTokenUseGuard());
    }

    @Bean
    @ConditionalOnProperty(name = "drive.redis.enabled", havingValue = "false", matchIfMissing = true)
    SsoSessionTokenUseGuard localSsoSessionTokenUseGuard() {
        return new LocalSsoSessionTokenUseGuard();
    }
}
