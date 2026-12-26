import com.github.jk1.license.filter.ExcludeTransitiveDependenciesFilter
import com.github.jk1.license.render.TextReportRenderer
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

plugins {
    java
    alias(libs.plugins.spring.boot)
    alias(libs.plugins.spring.dependency.management)
    alias(libs.plugins.license.report)
    alias(libs.plugins.spotless)
}

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(25)
    }
}

// 배포 jar 이름 Stowbase-2.0.0_yyyyMMddHHmm.jar — 설치 스크립트(StowbaseInstaller …/bin/env.sh)가 Stowbase-*.jar 로 찾는다.
// 빌드 시각은 /api/v1/build 가 BuildProperties(currentTime·finalName)로 내려준다
val buildTime: String = ZonedDateTime.now(ZoneId.of("Asia/Seoul")).format(DateTimeFormatter.ofPattern("yyyyMMddHHmm"))
val finalName = "${project.name}-${project.version}_$buildTime"

repositories {
    mavenCentral()
    // Governance SDK 는 Maven Central 에 배포되지 않아 전달본(zip)을 푼 파일 기반 저장소를 쓴다
    maven {
        name = "governanceSdkFile"
        url = uri(layout.projectDirectory.dir("governance-sdk/repository"))
        mavenContent { releasesOnly() }
    }
}

dependencyManagement {
    imports {
        mavenBom(libs.spring.ai.bom.get().toString())
    }
}

// 트레이스는 앱 의존성이 아니라 OpenTelemetry Java agent 가 만든다 — build/otel/opentelemetry-javaagent.jar 로 복사만 하고 -javaagent 로 붙인다.
// 앱의 opentelemetry-api(Boot 관리 버전) 보다 같거나 높아야 한다
val otelAgent: Configuration = configurations.create("otelAgent") { isTransitive = false }

configurations {
    // 로깅은 log4j2 — 모든 starter 가 끌어오는 logback(starter-logging)을 한 번에 뺀다
    all { exclude(group = "org.springframework.boot", module = "spring-boot-starter-logging") }
    // 앱 코드는 Jackson 3(tools.jackson) 만 쓴다. Jackson 2 는 jjwt-jackson·governance-sdk 가 런타임에만 쓰므로
    // 컴파일 클래스패스에서 빼서 실수로 com.fasterxml.jackson.databind 를 import 하면 컴파일 에러가 나게 한다 (annotations 는 3 도 공용)
    listOf(compileClasspath, testCompileClasspath).forEach {
        it {
            exclude(group = "com.fasterxml.jackson.core", module = "jackson-databind")
            exclude(group = "com.fasterxml.jackson.core", module = "jackson-core")
            listOf("datatype", "dataformat", "module").forEach { g -> exclude(group = "com.fasterxml.jackson.$g") }
        }
    }
}

// 의존성 잠금 — 전이 의존성의 버전 범위(예: Tika 가 끌어오는 bcpkix [1.81,1.82))까지 gradle.lockfile 에 고정한다.
// 새 버전이 나와도 어제와 같은 jar 로 빌드되고(재현 가능), 버전이 바뀌면 PR diff 에 드러난다.
// 의존성·버전 카탈로그를 바꾸면 './gradlew dependencies --write-locks' 로 잠금을 다시 쓰고 같은 커밋에 넣는다
dependencyLocking { lockAllConfigurations() }

dependencies {
    // Web·보안
    implementation(libs.spring.boot.starter.webmvc)
    implementation(libs.spring.boot.starter.restclient) // Boot 4 부터 RestClient·RestTemplate 자동 설정(RestClient.Builder 빈)은 전용 starter
    implementation(libs.spring.boot.starter.validation)
    implementation(libs.spring.boot.starter.security)
    implementation(libs.spring.security.oauth2.jose) // OIDC ID Token 검증 (NimbusJwtDecoder)
    implementation(libs.spring.boot.starter.security.oauth2.authorization.server) // MCP OAuth 인가 서버
    implementation(libs.spring.boot.starter.session.jdbc) // AS 세션의 멀티 WAS 공유 (MCP_OAUTH_BRIDGE_FLOW.md)
    implementation(libs.spring.ai.starter.mcp.server.webmvc) // MCP Server (Streamable HTTP)
    implementation(libs.spring.boot.starter.aspectj)
    implementation(libs.spring.boot.starter.log4j2)
    runtimeOnly(libs.jackson2.dataformat.yaml) // log4j2 YAML 설정(log/log4j2-*.yml) 파서는 Jackson 2 — Boot 3 땐 springdoc 2 가 끌어왔다
    implementation(libs.spring.boot.starter.mail)
    implementation(libs.springdoc.openapi.starter.webmvc.ui)
    implementation(libs.jackson.dataformat.xml)

    // 데이터 — JdbcClient·JPA(쓰기 리포 위임)·jOOQ(조회·upsert·배치, 생성 코드는 src/main/jooq) 가 JpaTransactionManager 하나에 같이 참여
    implementation(libs.spring.boot.starter.data.jdbc)
    implementation(libs.spring.boot.starter.data.jpa)
    implementation(libs.spring.boot.starter.jooq)
    implementation(libs.spring.boot.starter.data.redis)
    implementation(libs.spring.boot.starter.flyway) // Boot 4 부터 Flyway 자동 설정은 전용 starter. PG 지원은 별도 모듈
    implementation(libs.flyway.database.postgresql)
    implementation(libs.p6spy.spring.boot.starter) // SQL 로그 — 켜는 건 local 프로필만. 2.x 는 Boot 4
    runtimeOnly(libs.postgresql)

    // 관측성(observability/) — /actuator/health·prometheus, agent span 에 테넌트·요청 상세를 붙이는 API(agent 없으면 no-op)
    implementation(libs.spring.boot.starter.actuator)
    implementation(libs.micrometer.registry.prometheus)
    implementation(libs.opentelemetry.api)
    otelAgent(libs.opentelemetry.javaagent)

    // 인증 — JWT, TOTP(Google Authenticator)
    implementation(libs.jjwt.api)
    runtimeOnly(libs.bundles.jjwt.runtime)
    implementation(libs.totp)
    implementation(files("src/main/resources/lib/common-encryptor.jar")) // com.hancom.cloud_office:common-encryptor:0.0.3-SNAPSHOT (저장소 미배포)

    // 스토리지(S3 호환) — 커넥션 풀을 코드에서 직접 설정(S3ClientConfig)하므로 apache-client 를 s3 와 같은 버전으로 고정
    implementation(libs.awssdk.s3)
    implementation(libs.awssdk.apache.client)

    // 스케줄러·재시도·요청 수 제한(Redis 버킷 공유, Redis 장애 중엔 WAS 마다 메모리 버킷)
    implementation(libs.shedlock.spring)
    implementation(libs.shedlock.provider.jdbc.template)
    implementation(libs.spring.retry)
    implementation(libs.bucket4j.core)
    implementation(libs.bucket4j.lettuce)
    implementation(libs.caffeine)

    // 문서 AI(docs/design/document-ai.md) — outbox → Kafka, 임베딩·요약(OpenAI). 검색 색인(OpenSearch)은 RestClient + Jackson 3 로 직접 부른다
    implementation(libs.spring.boot.starter.kafka)
    implementation(libs.spring.ai.starter.model.openai)

    // MCP stowbase_read_file·문서 AI 추출기 — 오피스/PDF 본문 추출, 평문 인코딩 감지(ICU: 신뢰도 문턱 검사)
    implementation(libs.tika.core)
    implementation(libs.tika.parsers.standard)
    implementation(libs.icu4j)

    // 썸네일 — ImageIO 가 못 읽는 CMYK JPEG·WebP. PDF(pdfbox)·EXIF(metadata-extractor)는 Tika 가 들여온 것을 쓴다
    implementation(libs.twelvemonkeys.imageio.jpeg)
    implementation(libs.twelvemonkeys.imageio.webp)

    // 유틸
    implementation(libs.mapstruct.core)
    implementation(libs.geoip2) // GeoLite2-Country
    implementation(libs.commons.csv)
    implementation(libs.commons.io)
    implementation(libs.httpclient5)
    implementation(libs.governance.sdk.json.jackson) // 감사 로그 → Governance 서버 (TFDRIVE-1612)


    compileOnly(libs.lombok)
    annotationProcessor(libs.lombok)
    annotationProcessor(libs.mapstruct.processor)

    testImplementation(libs.spring.boot.starter.test)
    testImplementation(libs.spring.boot.starter.security.test)
    testImplementation(libs.spring.boot.starter.webmvc.test)
    testImplementation(libs.testcontainers.postgresql) // 테스트 DB(jdbc:tc: URL, Docker 필요)
    testImplementation(libs.testcontainers.kafka) // 문서 AI 파이프라인 통합 테스트(Kafka). OpenSearch 는 GenericContainer
    testImplementation(libs.embedded.redis)
    testImplementation(libs.archunit.junit6) // 패키지 경계 검사(ArchitectureTest)
    compileOnly(libs.spring.modulith.api) // package-info 의 @ApplicationModule — 실행에는 필요 없다
    testImplementation(libs.spring.modulith.core) // 모듈 의존 검사(ModularityTest)
    testImplementation(libs.h2)
    testRuntimeOnly(libs.junit.platform.launcher)
    testCompileOnly(libs.lombok)
    testAnnotationProcessor(libs.lombok)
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

val copyOtelAgent = tasks.register<Copy>("copyOtelAgent") {
    description = "OpenTelemetry Java agent 를 build/otel/opentelemetry-javaagent.jar 로 복사한다."
    from(otelAgent)
    into(layout.buildDirectory.dir("otel"))
    rename { "opentelemetry-javaagent.jar" }
}

tasks.classes { dependsOn(copyOtelAgent) }

// ── 배포 jar — API 만 담는다. 화면(StowbaseFront)은 nginx 이미지(stowbase-web)가 서빙한다(docs/design/front-separation.md) ──
tasks.bootJar { archiveFileName = "$finalName.jar" }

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
    // 해석하므로 OS 시간대에 따라 결과가 달라진다(CI 러너는 UTC). 테스트 JVM 을 StowbaseTime 기본 시간대(Asia/Seoul)로 고정한다
    jvmArgs("-Duser.timezone=Asia/Seoul")
    forwardedTestProperties.forEach { key ->
        providers.systemProperty(key).orNull?.let { systemProperty(key, it) }
    }
}

// OpenApiExportTest 가 커밋된 docs/openapi 와 코드로 만든 문서를 비교한다 — 문서만 바뀌어도 test 가 다시 돌게 입력으로 잡는다(빌드 캐시)
tasks.named<Test>("test") {
    inputs.dir("../docs/openapi").withPathSensitivity(PathSensitivity.RELATIVE).withPropertyName("openapiDocs")
}

// OpenAPI 문서 내보내기 — 리포 루트 docs/openapi/ 에 stowbase-api.json(전체)·stowbase-public-api.json(외부 공개)을 쓴다.
//   ./gradlew openapiExport
// OpenApiExportTest 하나만 openapi.export=true 로 돌린다. 웹 계층(@WebMvcTest)만 띄우므로 DB·Redis 가 필요 없다
val openapiExport = tasks.register<Test>("openapiExport") {
    group = "documentation"
    description = "OpenAPI 문서를 docs/openapi/ 로 내보낸다."
    testClassesDirs = sourceSets.test.get().output.classesDirs
    classpath = sourceSets.test.get().runtimeClasspath
    filter { includeTestsMatching("*.OpenApiExportTest") }
    systemProperty("openapi.export", "true")
    outputs.upToDateWhen { false }
}

// AI 어시스턴트 라우터 실제 모델 평가(docs/design/ai-assistant-nl-search.md §8) — 외부 호출·비용이 있어 CI·test 에서 빠진다.
//   OPENAI_API_KEY=... ./gradlew assistantRouteEval [-Dllm.eval.models=gpt-4.1-mini,gpt-5.4-mini] [-Dllm.eval.reasoning-effort=none]
// 결과: build/reports/llm-eval/assistant-route-{model}.md
tasks.register<Test>("assistantRouteEval") {
    group = "verification"
    description = "AI 어시스턴트 라우터를 실제 모델로 평가한다(route-eval.jsonl)."
    testClassesDirs = sourceSets.test.get().output.classesDirs
    classpath = sourceSets.test.get().runtimeClasspath
    filter { includeTestsMatching("*.AssistantRouteEvalTest") }
    systemProperty("llm.eval", "true")
    listOf("llm.eval.models", "llm.eval.reasoning-effort").forEach { key ->
        providers.systemProperty(key).orNull?.let { systemProperty(key, it) }
    }
    outputs.upToDateWhen { false }
}

// AI 묻기 적중률(docs/design/document-ai-measurement.md) — 정답을 아는 질문으로 LLM 에 넘기는 근거를 채점한다. 외부 호출·비용이 있어 CI·test 에서 빠진다.
//   OPENAI_API_KEY=... ./gradlew retrievalEval [-Dretrieval.eval.models=이름:차원,...] [-Dstowbase.test.opensearch.image=...]
// 결과: build/reports/retrieval-eval/{model}.md
tasks.register<Test>("retrievalEval") {
    group = "verification"
    description = "AI 묻기가 정답 문서를 찾는 비율을 임베딩 모델별로 잰다(docai/retrieval)."
    testClassesDirs = sourceSets.test.get().output.classesDirs
    classpath = sourceSets.test.get().runtimeClasspath
    filter { includeTestsMatching("*.RetrievalEvalTest") }
    systemProperty("retrieval.eval", "true")
    listOf("retrieval.eval.models", "retrieval.eval.noise", "retrieval.eval.pages", "retrieval.eval.pairs", "stowbase.test.opensearch.image").forEach { key ->
        providers.systemProperty(key).orNull?.let { systemProperty(key, it) }
    }
    providers.systemPropertiesPrefixedBy("stowbase.document.").get().forEach { (key, value) -> systemProperty(key, value) }
    outputs.upToDateWhen { false }
}

// OCR 정확도 측정(docs/design/ocr.md "측정") — 정답을 아는 스캔본을 그려 실제 추출기로 읽는다. 오래 걸려 CI·test 에서 빠진다.
//   ./gradlew ocrAccuracyEval [-Docr.eval.command=tesseract 경로] [-Docr.eval.fonts=나눔 글꼴 폴더]
// 결과: build/reports/ocr-eval/accuracy.md
tasks.register<Test>("ocrAccuracyEval") {
    group = "verification"
    description = "합성 스캔본으로 OCR 정확도를 잰다."
    testClassesDirs = sourceSets.test.get().output.classesDirs
    classpath = sourceSets.test.get().runtimeClasspath
    filter { includeTestsMatching("*.OcrAccuracyEvalTest") }
    systemProperty("ocr.eval", "true")
    listOf("ocr.eval.command", "ocr.eval.fonts").forEach { key ->
        providers.systemProperty(key).orNull?.let { systemProperty(key, it) }
    }
    outputs.upToDateWhen { false }
}

// ── 코드 포맷(Spotless) ──
// ratchetFrom: main 대비 바뀐 파일만 포맷·검사한다. 기존 코드를 한꺼번에 바꾸지 않고, 손댄 파일부터 점진적으로 맞춘다.
//   ./gradlew spotlessApply   바뀐 파일 포맷
//   ./gradlew spotlessCheck   CI 검사(어긋나면 실패)
// 기준 브랜치가 없으면(얕은 clone 등) git fetch origin main 후 실행한다.
spotless {
    ratchetFrom("origin/main")
    java {
        target("src/**/*.java")
        targetExclude("src/main/jooq/**")
        palantirJavaFormat(libs.versions.palantir.java.format.get())
        removeUnusedImports()
        trimTrailingWhitespace()
        endWithNewline()
    }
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
// 프로젝트 툴체인으로 실행한다(jOOQ 3.21 은 Java 21+). 실행 JVM 이 21 이상이면 테이블 클래스에 @SuppressWarnings "this-escape" 가 붙는다
val jooqCodegenSourceSet: SourceSet = sourceSets.create("jooqCodegen")

dependencies {
    "jooqCodegenImplementation"(libs.jooq.codegen)
    "jooqCodegenImplementation"(libs.flyway.database.postgresql)
    "jooqCodegenImplementation"(libs.testcontainers.postgresql)
    "jooqCodegenRuntimeOnly"(libs.postgresql)
    "jooqCodegenRuntimeOnly"(libs.slf4j.simple)
}

/** 임시 PG 에 마이그레이션을 적용해 [targetDir] 에 jOOQ 코드를 생성하도록 [JavaExec] 를 설정한다 — 재생성·검증이 같은 설정을 쓴다 */
fun JavaExec.generateJooqInto(targetDir: File) {
    classpath = jooqCodegenSourceSet.runtimeClasspath
    mainClass = "com.stowbase.codegen.JooqCodegen"
    javaLauncher = javaToolchains.launcherFor(java.toolchain)
    systemProperties(
        // PG 이미지·DB 이름은 application-test.yml 의 jdbc:tc URL 과 맞춘다
        "codegen.pg-image" to "postgres:18",
        "codegen.db-name" to "t_stowbase",
        "codegen.migration-dir" to file("src/main/resources/db/migration").absolutePath,
        "codegen.config-file" to file("jooq-codegen.xml").absolutePath,
        "codegen.target-dir" to targetDir.absolutePath,
        "codegen.package" to "com.stowbase.jooq",
    )
}

tasks.register<JavaExec>("jooqCodegen") {
    group = "jooq"
    description = "Flyway 마이그레이션을 적용한 임시 PG 에서 jOOQ 코드(src/main/jooq)를 다시 생성한다."
    generateJooqInto(file("src/main/jooq"))
}

// ── jOOQ 생성 코드 검증 ──────────────────────────────────────────────────────────────
//   ./gradlew jooqVerify   (Docker 필요, check 에 포함)
// 마이그레이션으로 다시 생성한 코드와 커밋된 src/main/jooq 가 같은지 본다 — 재생성을 잊었거나 생성 코드를 손으로 고치면 실패한다.
// 입력(마이그레이션·설정·생성기·src/main/jooq)이 그대로면 Gradle 이 건너뛰므로, 스키마를 바꾼 빌드에서만 컨테이너를 띄운다.
val jooqVerifyGenerate = tasks.register<JavaExec>("jooqVerifyGenerate") {
    group = "jooq"
    description = "검증용으로 jOOQ 코드를 build/ 아래에 다시 생성한다."
    val target = layout.buildDirectory.dir("jooq-verify").get().asFile
    generateJooqInto(target)
    inputs.dir("src/main/resources/db/migration").withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.file("jooq-codegen.xml").withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.files(jooqCodegenSourceSet.runtimeClasspath).withNormalizer(ClasspathNormalizer::class)
    outputs.dir(target)
}

tasks.register("jooqVerify") {
    group = "verification"
    description = "커밋된 jOOQ 생성 코드(src/main/jooq)가 마이그레이션으로 다시 생성한 결과와 같은지 검사한다."
    val generated = jooqVerifyGenerate.map { it.outputs.files.singleFile }
    val committed = file("src/main/jooq")
    val marker = layout.buildDirectory.file("jooq-verify.ok")
    inputs.files(generated).withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.dir(committed).withPathSensitivity(PathSensitivity.RELATIVE)
    outputs.file(marker)
    doLast {
        fun tree(root: File) = root.walkTopDown().filter { it.isFile }.associateBy { it.relativeTo(root).invariantSeparatorsPath }
        val expected = tree(generated.get())
        val actual = tree(committed)
        val diff = (expected.keys + actual.keys).sorted().filter { path ->
            val e = expected[path]
            val a = actual[path]
            e == null || a == null || !e.readBytes().contentEquals(a.readBytes())
        }
        if (diff.isNotEmpty()) {
            throw GradleException(
                "src/main/jooq 가 마이그레이션으로 생성한 결과와 다르다(${diff.size}개 파일) — 손으로 고치지 말고 " +
                    "'./gradlew jooqCodegen' 으로 다시 생성해 커밋한다.\n" +
                    diff.take(10).joinToString("\n") { path ->
                        "  " + when {
                            path !in actual -> "없음(생성돼야 함): $path"
                            path !in expected -> "남는 파일(생성되지 않음): $path"
                            else -> "내용 다름: $path"
                        }
                    })
        }
        marker.get().asFile.writeText("ok\n")
    }
}

tasks.named("check") { dependsOn("jooqVerify") }
