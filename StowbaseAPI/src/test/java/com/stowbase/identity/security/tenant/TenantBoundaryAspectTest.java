package com.stowbase.identity.security.tenant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNoException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.stowbase.common.exception.ApiRuntimeException;
import com.stowbase.common.security.TenantContext;
import com.stowbase.identity.apikey.exception.ApiKeyErrorCode;
import com.stowbase.identity.apikey.service.ApiKeyFindService;
import com.stowbase.identity.security.tenant.annotation.TenantApiKey;
import com.stowbase.identity.security.tenant.annotation.TenantUser;
import com.stowbase.identity.user.exception.UserErrorCode;
import com.stowbase.identity.user.service.UserFindService;
import java.lang.annotation.Annotation;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;
import org.aspectj.lang.annotation.Before;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.aop.aspectj.AspectJExpressionPointcut;
import org.springframework.aop.aspectj.annotation.AspectJProxyFactory;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.type.filter.AnnotationTypeFilter;
import org.springframework.stereotype.Controller;
import org.springframework.util.ClassUtils;

/** 다른 테넌트의 사용자·API 키 번호를 막는 검증이 실제로 걸리는지 */
class TenantBoundaryAspectTest {

    private static final int MINE = 1;
    private static final int OTHERS = 2;

    private final UserFindService userFindService = mock(UserFindService.class);
    private final ApiKeyFindService apiKeyFindService = mock(ApiKeyFindService.class);
    private final Target target = proxy();

    static class Target {
        public void user(String first, @TenantUser Integer userSeq, String last) {}

        public void apiKey(@TenantApiKey Integer apiKeySeq) {}
    }

    @BeforeEach
    void setUp() {
        TenantContext.set(MINE);
        when(userFindService.findTenantSeqByUserSeq(10)).thenReturn(MINE);
        when(userFindService.findTenantSeqByUserSeq(20)).thenReturn(OTHERS);
        when(apiKeyFindService.findTenantSeqByApiKeySeq(10)).thenReturn(MINE);
        when(apiKeyFindService.findTenantSeqByApiKeySeq(20)).thenReturn(OTHERS);
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Test
    @DisplayName("다른 테넌트의 번호면 없는 것으로 답한다")
    void rejectsOtherTenant() {
        assertThatNoException().isThrownBy(() -> target.user("a", 10, "b"));
        assertThatNoException().isThrownBy(() -> target.apiKey(10));
        assertThatThrownBy(() -> target.user("a", 20, "b"))
                .isInstanceOfSatisfying(
                        ApiRuntimeException.class,
                        e -> assertThat(e.getCode()).isEqualTo(UserErrorCode.USER_NOT_FOUND));
        assertThatThrownBy(() -> target.apiKey(20))
                .isInstanceOfSatisfying(
                        ApiRuntimeException.class,
                        e -> assertThat(e.getCode()).isEqualTo(ApiKeyErrorCode.API_KEY_NOT_FOUND));
    }

    @Test
    @DisplayName("어노테이션을 단 컨트롤러 메서드는 패키지와 관계없이 모두 검증 대상이다")
    void coversEveryAnnotatedControllerMethod() throws Exception {
        AspectJExpressionPointcut pointcut = new AspectJExpressionPointcut();
        pointcut.setExpression(Arrays.stream(TenantBoundaryAspect.class.getDeclaredMethods())
                .map(method -> method.getAnnotation(Before.class))
                .filter(Objects::nonNull)
                .findFirst()
                .orElseThrow()
                .value());

        List<Method> annotated = controllers()
                .flatMap(type -> Arrays.stream(type.getDeclaredMethods()))
                .filter(TenantBoundaryAspectTest::hasTenantParameter)
                .toList();

        assertThat(annotated)
                .hasSizeGreaterThanOrEqualTo(15)
                .allSatisfy(method -> assertThat(pointcut.matches(method, method.getDeclaringClass()))
                        .isTrue());
    }

    private Target proxy() {
        AspectJProxyFactory factory = new AspectJProxyFactory(new Target());
        factory.addAspect(new TenantBoundaryAspect(userFindService, apiKeyFindService));
        return factory.getProxy();
    }

    private static Stream<Class<?>> controllers() {
        var scanner = new ClassPathScanningCandidateComponentProvider(false);
        scanner.addIncludeFilter(new AnnotationTypeFilter(Controller.class));
        return scanner.findCandidateComponents("com.stowbase").stream()
                .map(definition -> ClassUtils.resolveClassName(definition.getBeanClassName(), null));
    }

    private static boolean hasTenantParameter(Method method) {
        return Arrays.stream(method.getParameterAnnotations())
                .flatMap(Arrays::stream)
                .map(Annotation::annotationType)
                .anyMatch(type -> type == TenantUser.class || type == TenantApiKey.class);
    }
}
