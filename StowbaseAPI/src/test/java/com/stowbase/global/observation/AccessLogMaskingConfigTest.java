package com.thinkfree.drive.global.observation;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import org.apache.catalina.valves.AccessLogValve;
import org.awaitility.Awaitility;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.autoconfigure.web.WebProperties;
import org.springframework.boot.tomcat.autoconfigure.TomcatServerProperties;
import org.springframework.boot.tomcat.autoconfigure.TomcatWebServerFactoryCustomizer;
import org.springframework.boot.tomcat.servlet.TomcatServletWebServerFactory;
import org.springframework.boot.web.server.WebServer;
import org.springframework.boot.web.server.autoconfigure.ServerProperties;
import org.springframework.mock.env.MockEnvironment;

class AccessLogMaskingConfigTest {

    private final TomcatServletWebServerFactory factory = new TomcatServletWebServerFactory(0);
    private final TomcatServerProperties properties = new TomcatServerProperties();

    @TempDir
    private Path directory;

    @Test
    @DisplayName("실제 Tomcat 이 쓴 로그 파일에 토큰이 남지 않는다")
    void writesMaskedFile() throws Exception {
        enableAccessLog();
        customize();
        WebServer server = factory.getWebServer();
        server.start();
        try (HttpClient client = HttpClient.newHttpClient()) {
            String base = "http://localhost:" + server.getPort();
            client.send(
                    HttpRequest.newBuilder(URI.create(base + "/files/download?dt=SECRET&ss=1"))
                            .header("Referer", base + "/s/?t=SECRET")
                            .build(),
                    HttpResponse.BodyHandlers.discarding());

            Path log = directory.resolve("web.log");
            Awaitility.await().until(() -> Files.exists(log) && Files.size(log) > 0);
            assertThat(Files.readString(log))
                    .isEqualToIgnoringNewLines(
                            "\"GET /files/download?dt=***&ss=1 HTTP/1.1\" | 404 | \"" + base + "/s/?t=***\"");
        } finally {
            server.stop();
        }
    }

    @Test
    @DisplayName("server.tomcat.accesslog 설정을 그대로 이어받는다")
    void keepsConfiguredProperties() {
        enableAccessLog();
        properties.getAccesslog().setMaxDays(3);
        properties.getAccesslog().setRenameOnRotate(true);
        properties.getAccesslog().setRequestAttributesEnabled(true);
        properties.getAccesslog().setCheckExists(true);
        bootCustomizer().customize(factory);
        AccessLogValve configured = accessLogValve();

        new AccessLogMaskingConfig().accessLogMaskingCustomizer().customize(factory);

        assertThat(accessLogValve())
                .isInstanceOf(MaskingAccessLogValve.class)
                .usingRecursiveComparison()
                .comparingOnlyFields(
                        "pattern",
                        "directory",
                        "prefix",
                        "suffix",
                        "fileDateFormat",
                        "encoding",
                        "maxDays",
                        "rotatable",
                        "renameOnRotate",
                        "buffered",
                        "checkExists",
                        "requestAttributesEnabled",
                        "ipv6Canonical",
                        "condition",
                        "conditionIf",
                        "localeName",
                        "maxLogMessageBufferSize",
                        "enabled")
                .isEqualTo(configured);
    }

    @Test
    @DisplayName("액세스 로그를 끄면 밸브를 만들지 않는다")
    void doesNothingWhenDisabled() {
        customize();

        assertThat(factory.getEngineValves()).noneMatch(AccessLogValve.class::isInstance);
    }

    private void enableAccessLog() {
        TomcatServerProperties.Accesslog accessLog = properties.getAccesslog();
        accessLog.setEnabled(true);
        accessLog.setDirectory(directory.toString());
        accessLog.setPrefix("web");
        accessLog.setRenameOnRotate(true);
        accessLog.setBuffered(false);
        accessLog.setPattern("\"%r\" | %s | \"%{Referer}i\"");
    }

    private void customize() {
        bootCustomizer().customize(factory);
        new AccessLogMaskingConfig().accessLogMaskingCustomizer().customize(factory);
    }

    private TomcatWebServerFactoryCustomizer bootCustomizer() {
        return new TomcatWebServerFactoryCustomizer(
                new MockEnvironment(), new ServerProperties(), properties, new WebProperties());
    }

    private AccessLogValve accessLogValve() {
        return factory.getEngineValves().stream()
                .filter(AccessLogValve.class::isInstance)
                .map(AccessLogValve.class::cast)
                .findFirst()
                .orElseThrow();
    }
}
