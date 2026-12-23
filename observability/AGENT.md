# OpenTelemetry Java agent 로 트레이스 받기

트레이스는 앱 코드(Micrometer Tracing + OTLP exporter)가 아니라 **OpenTelemetry Java agent** 가 만든다.
메트릭·로그는 예전 그대로 Micrometer·Log4j2 가 만든다.

| | 누가 만드나 | 어디로 |
|---|---|---|
| 메트릭 | Micrometer (`/actuator/prometheus`) — 커스텀 지표 포함 그대로 | Alloy scrape → Prometheus |
| 트레이스 | OpenTelemetry Java agent (바이트코드 계측) | OTLP push → Alloy :4318 → Tempo |
| 로그 | Log4j2 파일 (agent 가 MDC 에 `traceId`·`spanId` 를 넣는다) | Alloy tail → Loki |
| exemplar | Micrometer 히스토그램 + `OtelAgentSpanContext`(agent 의 현재 span) | Prometheus |

agent 는 메트릭·로그는 보내지 않게 끈다(`OTEL_METRICS_EXPORTER=none`, `OTEL_LOGS_EXPORTER=none`) — 켜면 같은 지표가 이름만 다르게 두 벌 들어간다.

## agent jar

설치할 필요 없다. 빌드할 때 Gradle 이 받아 `StowbaseAPI/build/otel/opentelemetry-javaagent.jar` 에 둔다
(`build.gradle.kts` 의 `copyOtelAgent`, 버전은 `gradle/libs.versions.toml` 의 `otel-agent`). 앱 jar 안에는 들어가지 않는다.
서버에 배포할 때는 이 jar 를 앱 jar 옆에 같이 둔다.

## 실행

```
java -javaagent:build/otel/opentelemetry-javaagent.jar -jar build/libs/Stowbase-*.jar
```

환경변수:

```
OTEL_SERVICE_NAME=stowbase-api
OTEL_RESOURCE_ATTRIBUTES=deployment.environment=local
OTEL_EXPORTER_OTLP_ENDPOINT=http://localhost:4318
OTEL_EXPORTER_OTLP_PROTOCOL=http/protobuf
OTEL_TRACES_EXPORTER=otlp
OTEL_METRICS_EXPORTER=none
OTEL_LOGS_EXPORTER=none
# 로그 패턴이 %X{traceId} 를 쓴다 — agent 기본 키(trace_id)를 맞춘다
OTEL_INSTRUMENTATION_COMMON_LOGGING_TRACE_ID=traceId
OTEL_INSTRUMENTATION_COMMON_LOGGING_SPAN_ID=spanId
# 필수: 실행 명령줄을 트레이스에 싣지 않는다. agent 는 password 만 가리고 나머지 인자(S3 secret 등)는 그대로 보낸다
OTEL_RESOURCE_DISABLED_KEYS=process.command_line,process.executable.path
```

샘플링은 앱에서 하지 않는다(전부 보냄) — Alloy 의 tail sampling 이 에러·5xx·느린 요청은 모두, 나머지는 10% 남긴다.
SQL 바인드 값은 agent 기본값대로 `?` 로 가려진다(`db.statement`).

## 코드에서 하는 것 (`opentelemetry-api` 만 의존, agent 없으면 아무 일도 안 한다)

- `TenantFilter` — 요청 span 에 `tenant.seq`
- `TraceIdRequestAttributeFilter` — 액세스 로그용 traceId, 요청 span 에 쿼리(토큰 마스킹)·`x-stowbase-role`·클라이언트 IP·요청 크기를 **요청 시작 때** 붙인다.
  agent 가 넣은 원본 `url.query` 를 마스킹 값으로 덮어쓴다. 끝날 때 붙이면 비동기 요청(다운로드 스트리밍)은 다른 스레드라 놓친다.
- `HttpRequestDetailObservationFilter` — 응답 크기(동기 요청만)
- `OtelAgentSpanContext` — exemplar 에 agent 의 traceId

## 기존(Micrometer Tracing)과 달라지는 것

| | 기존 | agent |
|---|---|---|
| 요청 span 이름 | `http get /api/v1/..` | `GET /api/v1/..` |
| 요청 span 속성 | `uri`, `outcome`, `status`, `method` | `http.route`, `http.response.status_code`, `http.request.method`, `url.path` |
| SQL span | `query` + `jdbc.query[0]` (datasource-proxy) | `SELECT <db>` + `db.statement` |
| 더 생기는 span | — | Redis(Lettuce), Spring Data 리포지토리 메서드, Hibernate 세션·커밋, S3 SDK 클라이언트(`url.full`·`aws.request_id`) |
| `/actuator` 요청 span | Spring 이 안 만든다 | agent 가 만든다 → Alloy `otelcol.processor.filter "actuator"` 가 버린다 |

Grafana 대시보드의 TraceQL 은 두 이름을 다 본다(`span.uri="$uri" || span.http.route="$uri"`,
`span.outcome="SERVER_ERROR" || span.http.response.status_code>=500`).

## 로컬에서 띄우기

- **"StowbaseAPI (loadtest)"** 실행 구성: `-javaagent` 와 위 환경변수(`deployment.environment=perf_1`)가 들어 있다.
  agent jar 는 Gradle 빌드(IntelliJ 빌드 포함) 때 받으므로 따로 할 일이 없다. 없으면 `StowbaseAPI` 에서 `./gradlew classes` 를 돌린다.
- **"StowbaseAPI"**(평소 개발) 실행 구성: agent 가 없다 — 트레이스 없이 뜬다. 트레이스를 보려면 VM 옵션에
  `-javaagent:build/otel/opentelemetry-javaagent.jar` 를, 환경변수에 위 값(`deployment.environment=local`)을 넣는다.
- 최소사양 스윕(`k6/run-sweep.ps1`)은 스크립트가 agent 를 붙여 띄운다(`-Env` → `deployment.environment`).

## 전환 때 비교한 결과 (2026-12, 같은 부하 30 TPS × 4분, 한 앱씩)

| | Micrometer Tracing | agent |
|---|---|---|
| p95 (전체) | 175ms | 174ms |
| 다운로드 요청 span 수 | 4 | 11 |
| exemplar (같은 시간대) | 884 | 874 |
| 메트릭 이름 | 151 | 145 (`jdbc_query_*` 6개 빠짐 — 대시보드에서 안 씀) |
| 비용 | — | Non-Heap +32MiB, 기동 +3초 |

알려진 차이: 비동기 다운로드 요청 span 에는 `http.response.body.size` 가 없다(span 이 먼저 닫힘).
Redis span `db.statement` 에 키 이름(`stowbase:bl:<토큰 해시>`)이 보인다(값은 안 실림).
요청 밖 DB 작업(스케줄러·기동)도 루트 트레이스가 되어 tail 샘플링 10% 로 일부 남는다.
