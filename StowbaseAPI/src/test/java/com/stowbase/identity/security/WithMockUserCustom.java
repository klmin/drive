package com.stowbase.identity.security;

import com.stowbase.identity.apikey.enums.ApiKeyScope;
import com.stowbase.identity.security.enums.AuthSource;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import org.springframework.security.test.context.support.WithSecurityContext;

@Retention(RetentionPolicy.RUNTIME)
@WithSecurityContext(factory = CustomSecurityContextFactory.class)
public @interface WithMockUserCustom {

    int userSeq() default 1;

    String userId() default "admin@example.com";

    String userName() default "관리자";

    String roles() default "ROLE_ADMIN";

    AuthSource authSource() default AuthSource.INTERNAL;

    int tenantSeq() default 1;

    /** 외부 API Key 인증에만 의미가 있다. 내부 JWT 는 scope 개념이 없어 비워 둔다 */
    ApiKeyScope[] scopes() default {};
}
