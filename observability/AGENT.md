# OpenTelemetry Java agent 로 트레이스 받기

이 브랜치(`experiment/otel-agent`)는 트레이스를 앱 코드(Micrometer Tracing + OTLP exporter) 대신
**OpenTelemetry Java agent** 가 만든다. 메트릭·로그는 그대로다.

| | 누가 만드나 | 어디로 |
|---|---|---|
| 메트릭 | Micrometer (`/actuator/prometheus`) — 커스텀 지표 포함 그대로 | Alloy scrape → Prometheus |
| 트레이스 | OpenTelemetry Java agent (바이트코드 계측) | OTLP push → Alloy :4318 → Tempo |
| 로그 | Log4j2 파일 (agent 가 MDC 에 `traceId`·`spanId` 를 넣는다) | Alloy tail → Loki |
| exemplar | Micrometer 히스토그램 + `OtelAgentSpanContext`(agent 의 현재 span) | Prometheus |

agent 는 메트릭·로그는 보내지 않게 끈다(`OTEL_METRICS_EXPORTER=none`, `OTEL_LOGS_EXPORTER=none`) — 켜면 같은 지표가 이름만 다르게 두 벌 들어간다.

## agent jar

설치할 필요 없다. 빌드할 때 Maven 이 받아 `DriveAPI/target/otel/opentelemetry-javaagent.jar` 에 둔다
(`pom.xml` 의 `copy-otel-javaagent`, 버전은 `otel-javaagent.version`). 앱 jar 안에는 들어가지 않는다.
서버에 배포할 때는 이 jar 를 앱 jar 옆에 같이 둔다.

## 실행

```
java -javaagent:target/otel/opentelemetry-javaagent.jar -jar target/Thinkfree-Drive-*.jar
```

환경변수:

```
OTEL_SERVICE_NAME=drive-api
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
- `TraceIdRequestAttributeFilter` — 액세스 로그용 traceId, 요청 span 에 쿼리(토큰 마스킹)·`x-drive-role`·클라이언트 IP·요청 크기를 **요청 시작 때** 붙인다.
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

## 두 앱 비교 (로컬)

기존 앱(8082/8091)과 agent 앱(8083/8093)을 같이 띄우고 같은 부하를 준다.
Alloy 는 agent 앱 메트릭·로그에 `variant="agent"` 를, agent 는 트레이스 resource 에 `drive.variant=agent` 를 붙인다.

- 대시보드: **Drive 관측 비교 — Micrometer Tracing vs OpenTelemetry agent** (`grafana/tools/gen-agent-compare.mjs` 로 만든다)
- agent 앱 로그 폴더: `C:/log/drive/agent/...` → 컨테이너 `/var/log/drive/agent/**`
- 부하: `docker compose --profile loadtest run --rm --no-deps k6 run -e BASE=http://host.docker.internal:8083/t/perf -e MODE=rate -e RATE=30 -e DURATION=4m /scripts/minspec.js`
