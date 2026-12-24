package com.stowbase.identity.security.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.stowbase.common.constants.StowbaseConstants;
import com.stowbase.identity.oauth2.constants.OAuth2Constants;
import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.core.type.filter.AnnotationTypeFilter;
import org.springframework.stereotype.Controller;
import org.springframework.util.ClassUtils;
import org.springframework.web.bind.annotation.RequestMapping;

/**
 * 설치본 nginx(StowbaseInstaller …/template/nginx/conf.d/stowbase.conf)는 정해진 백엔드 경로만 프록시하고 나머지는 정적 화면으로 본다
 * (docs/design/front-separation.md §2). {@code /api} 밖에서 응답하는 컨트롤러가 새로 생겼는데 nginx 정규식에 없으면
 * 운영에서만 404 화면이 나온다 — 컨트롤러 매핑을 모아 정규식과 대조한다.
 */
@DisplayName("nginx 백엔드 경로 — /api 밖 컨트롤러 매핑이 nginx 프록시 규칙에 들어 있다")
class NginxBackendPathsTest {

    private static final Path NGINX_CONF =
            Path.of("../StowbaseInstaller/compose/stowbase/template/nginx/conf.d/stowbase.conf");
    private static final Pattern BACKEND_LOCATION =
            Pattern.compile("location ~ (\\^\\(/t/[^)]+\\)\\?/\\(.+?\\)\\(/\\|\\$\\)) \\{");
    private static final Pattern PATH_VARIABLE = Pattern.compile("\\{[^}]+}");
    /** 서블릿 컨테이너가 내부 forward 로만 부르는 경로 — 외부에서 들어오지 않으므로 프록시하지 않는다 */
    private static final Set<String> INTERNAL_ONLY = Set.of("/error");

    private static Pattern backend;

    @BeforeAll
    static void readNginxRule() throws IOException {
        Matcher m = BACKEND_LOCATION.matcher(Files.readString(NGINX_CONF));
        assertThat(m.find()).as("stowbase.conf 에서 백엔드 location 정규식을 찾지 못함").isTrue();
        backend = Pattern.compile(m.group(1));
    }

    @Test
    @DisplayName("/api 밖 컨트롤러 경로는 접두 없이·PATH 테넌트 접두로 모두 백엔드로 간다")
    void controllerPathsOutsideApiAreProxied() {
        Set<String> outside = controllerPathsOutsideApi();

        assertThat(outside)
                .as("스캔이 동작하는지 — 알려진 /api 밖 컨트롤러")
                .contains("/branding/images/x", OAuth2Constants.REGISTRATION_PATH);
        assertThat(outside).allSatisfy(path -> {
            assertThat(isBackend(path)).as("nginx 가 백엔드로 보내야 함: %s", path).isTrue();
            assertThat(isBackend("/t/acme" + path))
                    .as("PATH 테넌트 접두: /t/acme%s", path)
                    .isTrue();
        });
    }

    @Test
    @DisplayName("컨트롤러가 아닌 백엔드 경로(MCP·OAuth2 AS·메타데이터)도 백엔드로 간다")
    void frameworkEndpointsAreProxied() {
        assertThat(List.of(
                        StowbaseConstants.MCP_ENDPOINT,
                        "/oauth2/authorize",
                        "/oauth2/token",
                        "/oauth2/jwks",
                        "/.well-known/openid-configuration",
                        "/.well-known/oauth-authorization-server/t/acme",
                        "/api/v1/files",
                        "/api/public/v1/files"))
                .allSatisfy(path -> assertThat(isBackend(path)).as(path).isTrue());
    }

    @Test
    @DisplayName("이름이 비슷한 화면 경로는 백엔드로 가지 않는다")
    void lookalikeScreenPathsStayStatic() {
        assertThat(List.of(
                        "/oauth2-login/",
                        "/oauth2-consent/",
                        "/api-docs",
                        "/apix",
                        "/mcpx",
                        "/drive/",
                        "/t/acme/drive/",
                        "/"))
                .allSatisfy(path -> assertThat(isBackend(path)).as(path).isFalse());
    }

    private static boolean isBackend(String path) {
        return backend.matcher(path).find();
    }

    /** {@code @Controller}·{@code @RestController} 의 클래스 × 메서드 매핑 중 {@code /api} 로 시작하지 않는 것(경로 변수는 x 로) */
    private static Set<String> controllerPathsOutsideApi() {
        ClassPathScanningCandidateComponentProvider scanner = new ClassPathScanningCandidateComponentProvider(false);
        scanner.addIncludeFilter(new AnnotationTypeFilter(Controller.class));
        Set<String> paths = new TreeSet<>();
        for (BeanDefinition bd : scanner.findCandidateComponents("com.stowbase")) {
            Class<?> type =
                    ClassUtils.resolveClassName(bd.getBeanClassName(), NginxBackendPathsTest.class.getClassLoader());
            if (isTestClass(type)) {
                continue;
            }
            for (String base : mappings(AnnotatedElementUtils.findMergedAnnotation(type, RequestMapping.class))) {
                for (Method method : type.getDeclaredMethods()) {
                    RequestMapping mapping = AnnotatedElementUtils.findMergedAnnotation(method, RequestMapping.class);
                    if (mapping == null) {
                        continue;
                    }
                    for (String sub : mappings(mapping)) {
                        String path = PATH_VARIABLE.matcher(join(base, sub)).replaceAll("x");
                        if (!path.equals("/api") && !path.startsWith("/api/") && !INTERNAL_ONLY.contains(path)) {
                            paths.add(path);
                        }
                    }
                }
            }
        }
        return paths;
    }

    /** 테스트 소스에 둔 가짜 컨트롤러는 운영에 없으므로 뺀다 — 테스트 클래스와 같은 출력 위치에서 왔는지로 가린다 */
    private static boolean isTestClass(Class<?> type) {
        return type.getProtectionDomain()
                .getCodeSource()
                .getLocation()
                .equals(NginxBackendPathsTest.class
                        .getProtectionDomain()
                        .getCodeSource()
                        .getLocation());
    }

    private static List<String> mappings(RequestMapping mapping) {
        if (mapping == null || mapping.path().length == 0) {
            return List.of("");
        }
        return new ArrayList<>(List.of(mapping.path()));
    }

    private static String join(String base, String sub) {
        String path = (base + "/" + sub).replaceAll("/+", "/");
        return path.length() > 1 && path.endsWith("/") ? path.substring(0, path.length() - 1) : path;
    }
}
