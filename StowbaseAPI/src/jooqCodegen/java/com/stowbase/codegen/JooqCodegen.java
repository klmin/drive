package com.stowbase.codegen;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import org.flywaydb.core.Flyway;
import org.jooq.codegen.GenerationTool;
import org.jooq.meta.jaxb.Configuration;
import org.jooq.meta.jaxb.Jdbc;
import org.jooq.meta.jaxb.Target;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * jOOQ 코드 재생성 — {@code ./gradlew jooqCodegen} 이 JDK 17 로 실행한다(build.gradle.kts 참고).
 * <ol>
 *   <li>임시 PostgreSQL 컨테이너를 띄운다(Testcontainers — 실패해도 컨테이너는 Ryuk 이 치운다)</li>
 *   <li>앱과 같은 Flyway 마이그레이션(db/migration) 전체를 적용한다</li>
 *   <li>jooq-codegen.xml(생성 대상·타입 매핑)에 접속 정보·출력 위치를 덧붙여 생성한다</li>
 * </ol>
 */
public final class JooqCodegen {

    private static final String USER = "test";
    private static final String PASSWORD = "test";

    private JooqCodegen() {}

    public static void main(String[] args) throws Exception {
        DockerImageName image =
                DockerImageName.parse(required("codegen.pg-image")).asCompatibleSubstituteFor("postgres");

        try (PostgreSQLContainer pg = new PostgreSQLContainer(image)
                .withDatabaseName(required("codegen.db-name"))
                .withUsername(USER)
                .withPassword(PASSWORD)) {
            pg.start();
            migrate(pg.getJdbcUrl());
            generate(pg.getJdbcUrl());
        }
    }

    private static void migrate(String url) {
        Flyway.configure()
                .dataSource(url, USER, PASSWORD)
                .locations("filesystem:" + required("codegen.migration-dir"))
                // application.yml spring.flyway 와 같게 — 이메일 템플릿의 ${...} 를 치환하지 않는다
                .placeholderReplacement(false)
                .cleanDisabled(true)
                .load()
                .migrate();
    }

    private static void generate(String url) throws Exception {
        Configuration configuration;
        try (InputStream in = Files.newInputStream(Path.of(required("codegen.config-file")))) {
            configuration = GenerationTool.load(in);
        }
        configuration.withJdbc(new Jdbc()
                .withDriver("org.postgresql.Driver")
                .withUrl(url)
                .withUser(USER)
                .withPassword(PASSWORD));
        configuration
                .getGenerator()
                .withTarget(new Target()
                        .withPackageName(required("codegen.package"))
                        .withDirectory(required("codegen.target-dir"))
                        .withClean(true));
        GenerationTool.generate(configuration);
    }

    private static String required(String key) {
        String value = System.getProperty(key);
        if (value == null || value.isBlank()) {
            throw new IllegalStateException("시스템 속성 " + key + " 가 없다");
        }
        return value;
    }
}
