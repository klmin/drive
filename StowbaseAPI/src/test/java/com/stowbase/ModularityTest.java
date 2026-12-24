package com.stowbase;

import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAPackage;
import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.TreeSet;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.modulith.core.ApplicationModules;

/**
 * 모듈 사이 의존 방향 검사 — 허용 방향은 각 모듈 package-info 의 {@code @ApplicationModule} 에 적는다.
 * 모듈 안쪽과 {@code common} 의 규칙은 {@link ArchitectureTest} 가 본다.
 */
@DisplayName("모듈 의존 방향")
class ModularityTest {

    /** 아직 끊지 못한 참조({@code 참조하는 클래스 -> 대상}). 줄이기만 한다 */
    private static final Path KNOWN_VIOLATIONS = Path.of("src/test/resources/modulith/known-violations.txt");

    private static final Pattern DEPENDENCY =
            Pattern.compile("via com\\.stowbase\\.(\\S+) -> com\\.stowbase\\.(\\S+)\\. ");
    private static final Pattern NESTED_OR_GENERATED = Pattern.compile("\\$.*|Impl$");

    @Test
    @DisplayName("허용하지 않은 방향의 참조는 알려진 목록과 정확히 같다 — 새로 생기면 끊고, 끊었으면 목록에서 지운다")
    void violationsMatchKnownList() throws Exception {
        var modules = ApplicationModules.of(StowbaseApplication.class, resideInAPackage("com.stowbase.jooq.."));

        var violations = new TreeSet<String>();
        modules.detectViolations().getMessages().stream()
                .filter(message -> !message.contains("uses field injection")) // MapStruct 생성 코드
                .map(ModularityTest::toDependency)
                .forEach(violations::add);

        assertThat(violations).containsExactlyInAnyOrderElementsOf(Files.readAllLines(KNOWN_VIOLATIONS));
    }

    private static String toDependency(String message) {
        var matcher = DEPENDENCY.matcher(message);
        return matcher.find() ? topLevel(matcher.group(1)) + " -> " + topLevel(matcher.group(2)) : message;
    }

    private static String topLevel(String className) {
        return NESTED_OR_GENERATED.matcher(className).replaceFirst("");
    }
}
