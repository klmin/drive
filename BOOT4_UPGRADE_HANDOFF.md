# Spring Boot 4.2 + Jackson 3 + JDK 25 업그레이드 — 작업 인계

> 새 세션에서 이어서 하기 위한 메모. **PR 머지 전에 이 파일은 지운다.**

## 현재 상태

- 브랜치: `ccr-06f4a58e-28oiar`. WIP 커밋 `100cd9d` 에서 Boot 4.2 + Jackson 3 로 **컴파일까지 성공**했다.
  - 대상: main, compileTest, jooqCodegen 소스셋
- PR: 아직 없음 (Draft 로 만들 예정)
- 백업: 업그레이드 직전 main 커밋 `b2f48b7` (Boot 3.5.16).
  - 이 환경에서는 태그 push 가 403 으로 막혀서, 로컬에서 직접 만든다.
  ```bash
  git tag backup/boot-3.5.16 b2f48b7 && git push origin backup/boot-3.5.16
  ```
- 전체 테스트 1차 실행 결과: **2893개 중 1010개 실패** (19분 소요). 대부분은 아래 **ApplicationContext 로딩 실패**가 연쇄된 것으로 보인다.
  - `ThinkfreeDriveApplicationTests > contextLoads()` 에서 `UnsatisfiedDependencyException` 가 7단 중첩된 끝에 `NoSuchBeanDefinitionException` 이 난다.
  - **원인 확인됨:** `RestClient.Builder` 빈이 없다.
    - 의존 체인: `brandingImageController` → … → `licenseAuthClientProvider` → `restClientFactory`
    - Boot 4 에서 RestClient 자동 설정이 `spring-boot-restclient` 모듈로 분리됐기 때문이다.
    - **해결: 카탈로그에 `spring-boot-starter-restclient` 를 추가한다.** (RestTemplate 을 쓰면 restclient 모듈이 함께 필요하다.)
  - 같이 실패한 것: `AbstractMvcTest` 계열, Repository(Testcontainers) 테스트, Controller 테스트, `initializationError` 다수
    - ContextLoader `failure threshold` 때문에 이후 테스트가 연쇄로 실패한다.

## 확정된 결정

| 항목 | 결정 |
|---|---|
| Spring Boot | **4.2.0** (Framework 7.1, Security 7.2, Hibernate 7.4, Flyway 12, jOOQ 3.21, Testcontainers 2) |
| Jackson | **3 로 한 번에 전환** (`tools.jackson.*`). 컴파일 클래스패스에서 Jackson 2 를 제외해, 2 를 쓰면 컴파일 에러가 나게 했다. |
| JDK | **25 로 상향** (Boot 4 테스트가 그린인 것을 확인한 뒤 **별도 커밋**으로) |
| 진행 방식 | 검증하면서 한 PR 로. 커밋은 단계별로 나눈다. |

## 남은 작업 (순서대로)

### 1. Boot 4.2 테스트 그린 만들기 (JDK 21 유지)

1. `spring-boot-starter-restclient` 를 추가한 뒤 `contextLoads` 가 통과하는지 확인한다.
   ```bash
   cd DriveAPI
   ./gradlew test --tests 'com.thinkfree.drive.ThinkfreeDriveApplicationTests' -Pfrontend.skip=true
   grep -o "No qualifying bean of type '[^']*'" build/test-results/test/TEST-com.thinkfree.drive.ThinkfreeDriveApplicationTests.xml
   ```
   - 원인 후보: Boot 4 모듈화로 빠진 auto-configuration.
     - 예: `RestTemplateBuilder` 는 `spring-boot-restclient`, 그 밖에 `HttpMessageConverters`, `JdbcTemplate`/`TransactionTemplate`, `ObjectMapper` 타입 주입이 있다.
     - Boot 4 에서는 `JsonMapper`(Jackson 3) 빈만 제공되므로, `com.fasterxml...ObjectMapper` 를 주입받는 곳이 남아 있으면 실패한다.
2. 전체 테스트를 다시 돌리고 남은 실패를 하나씩 수정한다.
   - 새 호환성 테스트 `OAuth2AuthorizationJackson2CompatibilityTest` 는 **아직 한 번도 실행하지 않았다.**
     - 기존 DB 에 Jackson 2 로 저장된 `oauth2_authorization` 행을 Jackson 3 로 읽을 수 있는지 검증한다.
3. `spring-boot-properties-migrator` 를 임시로 `runtimeOnly` 에 추가해 기동한 뒤, 경고가 난 설정 키를 바꾸고 의존성을 다시 뺀다.
   - 의심 키: `server.forward-headers-strategy`, `spring.session.*`, `management.*`
4. `./gradlew jooqCodegen` 을 다시 돌려 생성 코드 diff 를 확인한다.
   - 현재는 런처를 JDK 17 로 고정해 두었다. jOOQ 3.21 이 17 에서 실행되지 않으면 런처를 21/25 로 올린다.
5. `./gradlew openapiExport` 결과를 커밋된 `docs/openapi` 와 비교한다.
   - springdoc 3 와 Jackson 3 로 바뀌면서 프로퍼티 순서나 default 값 표기가 달라질 수 있다.
6. 프론트를 포함해 `./gradlew bootJar` 를 돌리고, jar 내용과 라이선스 리포트를 확인한다.
7. deprecation lint 를 `--rerun-tasks` 로 다시 돌린다.
   - 남는 것으로 알고 있는 경고:
     - RestTemplate (Nimbus `JwkSetUriJwtDecoderBuilder` 가 `RestOperations` 만 받아서 남겨야 함)
     - `Locale(String,String)`
     - `setRoleHierarchy`
8. 커밋한다: `build(DriveAPI): Spring Boot 4.2 + Jackson 3 업그레이드`

### 2. JDK 25 + Gradle 9 (별도 커밋)

- `gradle-wrapper.properties`: 8.14.3 → **9.x 최신**. Gradle 8 로는 Java 25 를 돌릴 수 없다.
  - 플러그인 호환성 확인: dependency-management 1.1.7, node-gradle 7.1.0, license-report 2.9, foojay
- `DriveAPI/build.gradle.kts`
  - `JavaLanguageVersion.of(21)` → `25`
  - jooqCodegen 런처 / `release` 정리
- `.github/workflows/ci.yml`, `codeql.yml`: `setup-java` 의 java-version 을 25 로
- `AGENTS.md` 등 문서의 "Spring Boot 3.5", "Java 21" 표기를 갱신
- 전체 테스트를 다시 돌린다.
- **리포 밖 (직접 처리)**: 운영 서버와 DriveInstaller 의 런타임 JDK 를 25 로, IntelliJ Gradle JVM/SDK 를 25 로

### 3. 마무리

- 브랜치에 push 하고 Draft PR 을 만든다. 본문에 적을 것:
  - jjwt-jackson 과 governance-sdk 는 런타임에서만 Jackson 2 를 쓴다.
  - RestTemplate 경고는 Security API 때문에 남긴다.
  - 백업 커밋은 `b2f48b7`.
  - OAuth2 저장 행 호환성 테스트를 추가했다.
- **이 파일(BOOT4_UPGRADE_HANDOFF.md)을 삭제한다.**

## 이미 바꾼 것 요약 (커밋 `100cd9d`)

- **버전 카탈로그** `DriveAPI/gradle/libs.versions.toml`
  - 버전: spring-boot 4.2.0, spring-ai 2.1.0, springdoc 3.2.1, p6spy 2.1.0, shedlock 7.12.0
  - Boot 버전을 덮어쓰던 블록(jackson, commons-lang3, log4j2, flyway, swagger)을 제거했다.
  - starter 이름을 바꿨다:
    - `webmvc`, `aspectj`, `session-jdbc`, `security-oauth2-authorization-server`, `flyway`, `security-test`, `webmvc-test`
    - `testcontainers-postgresql` 은 좌표가 바뀌었다.
- **Jackson 3**
  - 패키지 일괄 치환: `com.fasterxml.jackson.{databind,core,dataformat}` → `tools.jackson.*`
  - 예외 클래스: `JacksonException`, `DatabindException`
  - 메서드: `asString()`/`isString()`, `propertyNames()`
  - 빌더: `JsonMapper.builder()` (불변 빌더)
- **OAuth2 Authorization Server (Security 7)**
  - `new OAuth2AuthorizationServerConfigurer()`
  - `OAuth2AuthorizationServerConfig.authorizationJsonMapper()`: `SecurityJacksonModules` 와 allowlist, `OAuth2UserPrincipal` mixin
  - Jdbc 서비스에 `JsonMapper*RowMapper` / `JsonMapper*ParametersMapper` 를 적용했다.
- **기타 API 이동 및 이름 변경**
  - `ErrorController` 와 `WebMvcRegistrations` 의 패키지
  - `AuthorizationManager.authorize`
  - `PAYLOAD_TOO_LARGE` → `CONTENT_TOO_LARGE`
  - Redis `SetCondition.upsert()`
  - `EnvironmentPostProcessor` 패키지 (`spring.factories` 키 포함)
  - 테스트 슬라이스 패키지 `org.springframework.boot.webmvc.test.autoconfigure`
  - Tomcat customizer 의 새 시그니처

## 환경 메모 (클라우드 세션)

- 테스트와 jooqCodegen 에는 Docker 가 필요하다. 컨테이너가 교체되면 dockerd 를 다시 띄운다.
- Maven Central 이 429 로 막히면 gradle 실행에 `-I` 로 mavenLocal 을 먼저 보는 init 스크립트를 붙이고, `~/.gradle/gradle.properties` 에 retry 설정을 둔다.
- 전체 테스트는 오래 걸린다. 백그라운드로 돌리고 `--continue` 를 붙인다.
