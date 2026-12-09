import com.github.gradle.node.npm.task.NpmTask
import com.github.jk1.license.filter.ExcludeTransitiveDependenciesFilter
import com.github.jk1.license.render.TextReportRenderer
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

plugins {
    java
    id("org.springframework.boot") version "3.5.16"
    id("io.spring.dependency-management") version "1.1.7"
    id("com.github.node-gradle.node") version "7.1.0"
    id("com.github.jk1.dependency-license-report") version "2.9"
}

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(21)
    }
}

// 배포 jar 이름 Thinkfree-Drive-2.0.0_yyyyMMddHHmm.jar — 설치 스크립트(DriveInstaller …/bin/env.sh)가 Thinkfree-Drive-*.jar 로 찾는다.
// 빌드 시각은 /api/v1/build 가 BuildProperties(currentTime·finalName)로 내려준다
val buildTime: String = ZonedDateTime.now(ZoneId.of("Asia/Seoul")).format(DateTimeFormatter.ofPattern("yyyyMMddHHmm"))
val finalName = "${project.name}-${project.version}_$buildTime"
val frontendSkip = providers.gradleProperty("frontend.skip").map(String::toBoolean).getOrElse(false)
val frontendDir: Directory = layout.projectDirectory.dir("../DriveFront")

repositories {
    mavenCentral()
    // Governance SDK 는 Maven Central 에 배포되지 않아 전달본(zip)을 푼 파일 기반 저장소를 쓴다
    maven {
        name = "governanceSdkFile"
        url = uri(layout.projectDirectory.dir("governance-sdk/repository"))
        mavenContent { releasesOnly() }
    }
}

// Boot 3.5.16 관리 버전 상향 (trivy 2026-07-21: jackson CVE-2026-54515 / commons-lang3 CVE-2025-48924 / log4j CVE-2025-68161 외 3건)
extra["jackson-bom.version"] = "2.21.5"
extra["commons-lang3.version"] = "3.20.0"
extra["log4j2.version"] = "2.26.1"
// Flyway: Boot 관리 11.7.2 는 PostgreSQL 18 미검증(기동마다 "upgrade recommended" 경고) — PG 18 지원 버전으로 상향. 앱과 jooqCodegen 이 같이 쓴다
extra["flyway.version"] = "11.20.3"

dependencyManagement {
    imports {
        mavenBom("org.springframework.ai:spring-ai-bom:1.1.8")
    }
}

// 트레이스는 앱 의존성이 아니라 OpenTelemetry Java agent 가 만든다 — build/otel/opentelemetry-javaagent.jar 로 복사만 하고 -javaagent 로 붙인다.
// 앱의 opentelemetry-api(Boot 관리 버전) 보다 같거나 높아야 한다
val otelAgent: Configuration by configurations.creating { isTransitive = false }

configurations {
    // 로깅은 log4j2 — 모든 starter 가 끌어오는 logback(starter-logging)을 한 번에 뺀다
    all { exclude(group = "org.springframework.boot", module = "spring-boot-starter-logging") }
}

dependencies {
    // Web·보안
    implementation("org.springframework.boot:spring-boot-starter-web")
    implementation("org.springframework.boot:spring-boot-starter-validation")
    implementation("org.springframework.boot:spring-boot-starter-security")
    implementation("org.springframework.security:spring-security-oauth2-jose") // OIDC ID Token 검증 (NimbusJwtDecoder)
    implementation("org.springframework.boot:spring-boot-starter-oauth2-authorization-server") // MCP OAuth 인가 서버
    implementation("org.springframework.session:spring-session-jdbc") // AS 세션의 멀티 WAS 공유 (MCP_OAUTH_BRIDGE_FLOW.md)
    implementation("org.springframework.ai:spring-ai-starter-mcp-server-webmvc") // MCP Server (Streamable HTTP)
    implementation("org.springframework.boot:spring-boot-starter-aop")
    implementation("org.springframework.boot:spring-boot-starter-log4j2")
    implementation("org.springframework.boot:spring-boot-starter-mail")
    implementation("org.springdoc:springdoc-openapi-starter-webmvc-ui:2.8.17")
    implementation("com.fasterxml.jackson.dataformat:jackson-dataformat-xml")

    // 데이터 — JdbcClient·JPA(쓰기 리포 위임)·jOOQ(조회·upsert·배치, 생성 코드는 src/main/jooq) 가 JpaTransactionManager 하나에 같이 참여
    implementation("org.springframework.boot:spring-boot-starter-data-jdbc")
    implementation("org.springframework.boot:spring-boot-starter-data-jpa")
    implementation("org.springframework.boot:spring-boot-starter-jooq")
    implementation("org.springframework.boot:spring-boot-starter-data-redis")
    implementation("org.flywaydb:flyway-core") // Flyway 10+ 는 PG 지원이 별도 모듈
    implementation("org.flywaydb:flyway-database-postgresql")
    implementation("com.github.gavlyukovskiy:p6spy-spring-boot-starter:1.12.1") // SQL 로그 — 켜는 건 local 프로필만. 2.x 는 Boot 4
    runtimeOnly("org.postgresql:postgresql")

    // 관측성(observability/) — /actuator/health·prometheus, agent span 에 테넌트·요청 상세를 붙이는 API(agent 없으면 no-op)
    implementation("org.springframework.boot:spring-boot-starter-actuator")
    implementation("io.micrometer:micrometer-registry-prometheus")
    implementation("io.opentelemetry:opentelemetry-api")
    otelAgent("io.opentelemetry.javaagent:opentelemetry-javaagent:2.34.0")

    // 인증 — JWT, TOTP(Google Authenticator)
    implementation("io.jsonwebtoken:jjwt-api:0.12.5")
    runtimeOnly("io.jsonwebtoken:jjwt-impl:0.12.5")
    runtimeOnly("io.jsonwebtoken:jjwt-jackson:0.12.5")
    implementation("dev.samstevens.totp:totp:1.7.1")
    implementation(files("src/main/resources/lib/common-encryptor.jar")) // com.hancom.cloud_office:common-encryptor:0.0.3-SNAPSHOT (저장소 미배포)

    // 스토리지(S3 호환) — 커넥션 풀을 코드에서 직접 설정(S3ClientConfig)하므로 apache-client 를 s3 와 같은 버전으로 고정
    implementation("software.amazon.awssdk:s3:2.30.26")
    implementation("software.amazon.awssdk:apache-client:2.30.26")

    // 스케줄러·재시도·요청 수 제한(Redis 버킷 공유, Redis 장애 중엔 WAS 마다 메모리 버킷)
    implementation("net.javacrumbs.shedlock:shedlock-spring:6.9.2")
    implementation("net.javacrumbs.shedlock:shedlock-provider-jdbc-template:6.9.2")
    implementation("org.springframework.retry:spring-retry:2.0.13")
    implementation("com.bucket4j:bucket4j_jdk17-core:8.14.0")
    implementation("com.bucket4j:bucket4j_jdk17-lettuce:8.14.0")
    implementation("com.github.ben-manes.caffeine:caffeine")

    // MCP drive_read_file — 오피스/PDF 본문 추출, 평문 인코딩 감지(ICU: 신뢰도 문턱 검사)
    implementation("org.apache.tika:tika-core:3.2.3")
    implementation("org.apache.tika:tika-parsers-standard-package:3.2.3")
    implementation("com.ibm.icu:icu4j:77.1")

    // 유틸
    implementation("org.mapstruct:mapstruct:1.5.5.Final")
    implementation("com.maxmind.geoip2:geoip2:4.0.0") // GeoLite2-Country
    implementation("org.apache.commons:commons-csv:1.14.1")
    implementation("commons-io:commons-io:2.20.0")
    implementation("org.apache.httpcomponents.client5:httpclient5:5.6.3")
    implementation("com.thinkfree.governance:governance-sdk-json-jackson:0.8.0") // 감사 로그 → Governance 서버 (TFDRIVE-1612)

    constraints {
        // Maven(가까운 쪽 우선)이 고르던 버전 유지 — Gradle(높은 쪽 우선)은 springdoc 의 2.2.47 로 올리는데,
        // 그러면 OpenAPI 문서(docs/openapi, Developers 플레이그라운드가 읽음)의 boolean 파라미터에서 "default": false 가 빠진다
        implementation("io.swagger.core.v3:swagger-annotations-jakarta") {
            version { strictly("2.2.38") }
        }
    }

    compileOnly("org.projectlombok:lombok")
    annotationProcessor("org.projectlombok:lombok")
    annotationProcessor("org.mapstruct:mapstruct-processor:1.5.5.Final")

    testImplementation("org.springframework.boot:spring-boot-starter-test")
    testImplementation("org.springframework.security:spring-security-test")
    testImplementation("org.testcontainers:postgresql") // 테스트 DB(jdbc:tc: URL, Docker 필요)
    testImplementation("it.ozimov:embedded-redis:0.7.2")
    testImplementation("com.h2database:h2")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
    testCompileOnly("org.projectlombok:lombok")
    testAnnotationProcessor("org.projectlombok:lombok")
}

sourceSets {
    // jOOQ 생성 코드(커밋된 정적 소스)를 평소 빌드에서 컴파일 — 생성 자체는 jooqCodegen 태스크일 때만
    main { java.srcDir("src/main/jooq") }
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
}

springBoot {
    buildInfo {
        properties {
            additional = mapOf("currentTime" to buildTime, "finalName" to finalName)
        }
    }
}

val copyOtelAgent by tasks.registering(Copy::class) {
    description = "OpenTelemetry Java agent 를 build/otel/opentelemetry-javaagent.jar 로 복사한다."
    from(otelAgent)
    into(layout.buildDirectory.dir("otel"))
    rename { "opentelemetry-javaagent.jar" }
}

tasks.classes { dependsOn(copyOtelAgent) }

// ── 프런트(DriveFront) 정적 빌드 → bootJar 의 static/ ──────────────────────────────
node {
    version = "22.12.0"
    download = true
    nodeProjectDir = frontendDir
}

val frontendBuild by tasks.registering(NpmTask::class) {
    group = "build"
    description = "DriveFront 정적 빌드(next build → out/)"
    args = listOf("run", "build")
    outputs.dir(frontendDir.dir("out"))
    outputs.upToDateWhen { false }
}

tasks.bootJar {
    archiveFileName = "$finalName.jar"
    if (!frontendSkip) {
        dependsOn(frontendBuild)
        from(frontendDir.dir("out")) { into("BOOT-INF/classes/static") }
    }
}

// plain jar(-plain.jar) 은 쓰지 않는다
tasks.jar { enabled = false }

// ── 테스트 ────────────────────────────────────────────────────────────────────────
// 실행 시 넘긴 -D 값 중 테스트가 읽는 것만 테스트 JVM 으로 넘긴다
val forwardedTestProperties = listOf("openapi.export.dir", "tfo.http.storage.classes", "tfo.http.storage.classpath")

tasks.withType<Test>().configureEach {
    useJUnitPlatform()
    // Gradle 테스트 JVM 의 기본 힙(-Xmx512m)으로는 캐시된 Spring 컨텍스트가 쌓여 OOM 이 난다(surefire 는 JVM 기본값 = 물리 메모리의 1/4)
    maxHeapSize = "2g"
    // 테스트 데이터가 timestamptz 컬럼에 '2026-01-10 00:00:00' 같은 문자열을 넣는다. PG 는 이를 세션 시간대(= JVM 기본 시간대)로
    // 해석하므로 OS 시간대에 따라 결과가 달라진다(CI 러너는 UTC). 테스트 JVM 을 DriveTime 기본 시간대(Asia/Seoul)로 고정한다
    jvmArgs("-Duser.timezone=Asia/Seoul")
    forwardedTestProperties.forEach { key ->
        providers.systemProperty(key).orNull?.let { systemProperty(key, it) }
    }
}

// OpenAPI 문서 내보내기 — 리포 루트 docs/openapi/ 에 drive-api.json(전체)·drive-public-api.json(외부 공개)을 쓴다.
//   ./gradlew openapiExport
// OpenApiExportTest 하나만 openapi.export=true 로 돌린다. 웹 계층(@WebMvcTest)만 띄우므로 DB·Redis 가 필요 없다
val openapiExport by tasks.registering(Test::class) {
    group = "documentation"
    description = "OpenAPI 문서를 docs/openapi/ 로 내보낸다."
    testClassesDirs = sourceSets.test.get().output.classesDirs
    classpath = sourceSets.test.get().runtimeClasspath
    filter { includeTestsMatching("*.OpenApiExportTest") }
    systemProperty("openapi.export", "true")
    outputs.upToDateWhen { false }
}

// ── 서드파티 라이선스 목록 → build/generated-licenses/THIRD-PARTY.txt (직접 의존성, compile·runtime) ──
licenseReport {
    outputDir = layout.buildDirectory.dir("generated-licenses").get().asFile.path
    configurations = arrayOf("runtimeClasspath")
    filters = arrayOf(ExcludeTransitiveDependenciesFilter())
    renderers = arrayOf(TextReportRenderer("THIRD-PARTY.txt"))
}

tasks.build { dependsOn(tasks.generateLicenseReport) }

// ── jOOQ 코드 재생성 ──────────────────────────────────────────────────────────────
//   ./gradlew jooqCodegen   (Docker 필요)
// 스키마(db/migration)를 바꿨을 때만 실행하고 결과(src/main/jooq)를 같은 커밋으로 올린다.
// 임시 PG 18(Testcontainers) 에 Flyway 마이그레이션 전체를 적용한 뒤 jooq-codegen.xml(생성 대상·타입 매핑) 설정으로 생성한다.
// 생성 코드는 손으로 고치지 않는다. 컨테이너는 실패해도 Testcontainers 가 치운다.
// JDK 17 로 실행한다 — 생성기가 실행 JVM 이 21 이상이면 모든 테이블 클래스에 @SuppressWarnings "this-escape" 를 붙여 커밋된 코드와 diff 가 생긴다
val jooqCodegenSourceSet: SourceSet = sourceSets.create("jooqCodegen")

dependencies {
    "jooqCodegenImplementation"("org.jooq:jooq-codegen")
    "jooqCodegenImplementation"("org.flywaydb:flyway-database-postgresql")
    "jooqCodegenImplementation"("org.testcontainers:postgresql")
    "jooqCodegenRuntimeOnly"("org.postgresql:postgresql")
    "jooqCodegenRuntimeOnly"("org.slf4j:slf4j-simple")
}

tasks.named<JavaCompile>(jooqCodegenSourceSet.compileJavaTaskName) {
    options.release = 17
}

val jooqCodegen by tasks.registering(JavaExec::class) {
    group = "jooq"
    description = "Flyway 마이그레이션을 적용한 임시 PG 에서 jOOQ 코드(src/main/jooq)를 다시 생성한다."
    classpath = jooqCodegenSourceSet.runtimeClasspath
    mainClass = "com.thinkfree.drive.codegen.JooqCodegen"
    javaLauncher = javaToolchains.launcherFor { languageVersion = JavaLanguageVersion.of(17) }
    systemProperties(
        // PG 이미지·DB 이름은 application-test.yml 의 jdbc:tc URL 과 맞춘다
        "codegen.pg-image" to "postgres:18",
        "codegen.db-name" to "t_drive",
        "codegen.migration-dir" to file("src/main/resources/db/migration").absolutePath,
        "codegen.config-file" to file("jooq-codegen.xml").absolutePath,
        "codegen.target-dir" to file("src/main/jooq").absolutePath,
        "codegen.package" to "com.thinkfree.drive.jooq",
    )
}
