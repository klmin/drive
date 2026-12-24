package com.stowbase.identity.security.tenant;

import com.stowbase.identity.apikey.exception.ApiKeyErrorCode;
import com.stowbase.identity.apikey.service.ApiKeyFindService;
import com.stowbase.identity.security.tenant.annotation.TenantApiKey;
import com.stowbase.identity.security.tenant.annotation.TenantUser;
import com.stowbase.identity.user.exception.UserErrorCode;
import com.stowbase.identity.user.service.UserFindService;
import java.lang.annotation.Annotation;
import java.util.Map;
import org.aspectj.lang.JoinPoint;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.annotation.Before;
import org.springframework.stereotype.Component;

/**
 * 컨트롤러 진입 시점에 자원별 tenant 경계 검증을 수행한다.
 *
 * <p>자원별 검증 방법({@link TenantResolver})을 어노테이션별로 Map에 등록(생성자에서 1회).
 * 실제 검증은 {@link TenantBoundarySupport}가 파라미터를 한 번만 순회하며 처리.
 *
 * <p>신규 자원 추가 시 {@link #resolvers} Map과 {@link #validate} 의 포인트컷에 추가한다.
 *
 * <ul>
 *   <li>{@link TenantUser} (Integer userSeq) → {@link UserFindService#findTenantSeqByUserSeq}, USER_NOT_FOUND</li>
 *   <li>{@link TenantApiKey} (Integer apiKeySeq) → {@link ApiKeyFindService#findTenantSeqByApiKeySeq}, API_KEY_NOT_FOUND</li>
 * </ul>
 *
 * <p>다건(List)은 별도 {@link TenantValidator} 사용.
 */
@Aspect
@Component
public class TenantBoundaryAspect {

    private final Map<Class<? extends Annotation>, TenantResolver<?>> resolvers;

    public TenantBoundaryAspect(UserFindService userFindService, ApiKeyFindService apiKeyFindService) {
        this.resolvers = Map.of(
                TenantUser.class,
                new TenantResolver<>(
                        Integer.class, userFindService::findTenantSeqByUserSeq, UserErrorCode.USER_NOT_FOUND),
                TenantApiKey.class,
                new TenantResolver<>(
                        Integer.class, apiKeyFindService::findTenantSeqByApiKeySeq, ApiKeyErrorCode.API_KEY_NOT_FOUND));
    }

    /** 패키지가 아니라 어노테이션으로 찾는다 — 컨트롤러를 옮겨도 검증이 빠지지 않는다. 자원을 추가하면 여기에도 어노테이션을 더한다 */
    @Before(
            "execution(* com.stowbase..*(.., @com.stowbase.identity.security.tenant.annotation.TenantUser (*), ..))"
                    + " || execution(* com.stowbase..*(.., @com.stowbase.identity.security.tenant.annotation.TenantApiKey (*), ..))")
    public void validate(JoinPoint joinPoint) {
        TenantBoundarySupport.validate(joinPoint, resolvers);
    }
}
