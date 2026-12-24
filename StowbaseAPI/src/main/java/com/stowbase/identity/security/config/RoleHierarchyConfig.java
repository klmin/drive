package com.stowbase.identity.security.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.access.hierarchicalroles.RoleHierarchy;
import org.springframework.security.access.hierarchicalroles.RoleHierarchyImpl;

@Configuration
public class RoleHierarchyConfig {

    /**
     * 슈퍼관리자는 관리자 권한을 포함한다. 관리자는 사용자를 포함하지 않는다 — 계정이 USER 역할을 따로 보유하고
     * 사용자 화면으로 로그인해야 드라이브 API 를 쓴다(다중 role, 토큰 = 로그인 화면 역할 1개).
     * HTTP 인가 DSL 과 {@code @EnableMethodSecurity} 가 이 빈을 자동으로 쓴다(MCP 의 직접 만든 매니저는 McpSecurityConfig 가 꽂는다).
     */
    @Bean
    static RoleHierarchy roleHierarchy() {
        return RoleHierarchyImpl.fromHierarchy("""
                ROLE_SUPER_ADMIN > ROLE_ADMIN
                """);
    }
}
