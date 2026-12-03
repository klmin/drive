# OpenTelemetry agent 전환 실험 — 인수인계 (2026-12-03)

새 세션은 이 파일부터 읽는다. 자세한 실행·설정은 `observability/AGENT.md`.

## 무엇을 하는 중인가
트레이스를 앱 코드(Micrometer Tracing + OTLP exporter + datasource-proxy)에서 **OpenTelemetry Java agent** 로 옮기는 실험.
메트릭은 Micrometer(`/actuator/prometheus` → Alloy scrape → Prometheus) 그대로, 로그도 파일 → Alloy → Loki 그대로.
업계에서 흔한 조합(agent 는 트레이스만, 메트릭·로그 exporter 는 끔)으로 정했다.

## 브랜치 · 폴더
| | 위치 | 상태 |
|---|---|---|
| `main` | `C:\intelliJProject\klmin-drive` | 손대지 않음(사용자 요청) |
| `backup/micrometer-observability` | 브랜치만 | 기존 Micrometer 관측 로직 보관(main 과 같은 커밋 798e14a) |
| `experiment/otel-agent` | 워크트리 `C:\intelliJProject\klmin-drive-otel-agent` | **변경 전부 여기, 아직 커밋 안 함** |

워크트리에 gitignore 된 `DriveAPI/.env`, `observability/.env` 를 main 에서 복사해 뒀다(로컬 비밀값 — 커밋 금지).
`DriveAPI/admin-users-failures-*.csv` 는 앱이 만든 파일, 커밋 대상 아님.

## 바뀐 것 (experiment/otel-agent)
**pom.xml**
- 뺌: `micrometer-tracing-bridge-otel`, `opentelemetry-exporter-otlp`, `datasource-micrometer:1.1.2`, `datasource-proxy:1.11.0`
- 넣음: `opentelemetry-api`(Boot 관리 버전, agent 없으면 no-op)
- `maven-dependency-plugin` `copy-otel-javaagent` → 빌드 때 `target/otel/opentelemetry-javaagent.jar`(2.34.0, `otel-javaagent.version`). git 에 jar 를 넣지 않고 누구나 빌드하면 받는다

**application.yml** — `management.tracing`·`management.otlp`·`management.opentelemetry` 삭제(→ `OTEL_*` 환경변수).
`observations.enable.spring.security: false`, `metrics.distribution`(히스토그램·S3 버킷·SLO)은 그대로.

**자바**
- `JdbcObservationConfig` 삭제(SQL span 은 agent)
- `global/observation/OtelAgentSpanContext`(새) + `ObservationConfig` 의 `SpanContext` 빈 → exemplar 에 agent traceId
- `TenantFilter` → `Span.current().setAttribute("tenant.seq", …)`
- `TraceIdRequestAttributeFilter` → `Span.current()` 로 traceId(액세스 로그용) + **요청 시작 때** `HttpRequestDetailObservationFilter.tagRequestSpan()` 호출
- `HttpRequestDetailObservationFilter` → 요청 쪽 값(마스킹 쿼리·x-drive-role·IP·요청 크기)은 시작 때 span 에, 응답 크기는 끝날 때 request 에 보관한 span 에
  (끝날 때 `Span.current()` 를 쓰면 비동기 다운로드는 다른 스레드라 값이 빠지던 버그를 고친 것)
- `GlobalFilterConfig` → `ObjectProvider<Tracer>` 제거
- 테스트: `TenantFilterTest`, `TraceIdRequestAttributeFilterTest`(마스킹·agent 없음 케이스 추가)

**observability/**
- `alloy/config.alloy`: agent 앱 scrape(8093, `variant="agent"`), `/actuator` 서버 span 버리는 `otelcol.processor.filter "actuator"`, tail sampling slow 정책에 `http.route` 조건, agent 로그 폴더(`/var/log/drive/agent/**`, `variant="agent"`)
- `docker-compose.yml`: alloy 에 `DRIVE_AGENT_METRICS_TARGETS`
- `overview.json`·`gen-overview.mjs`: TraceQL 이 두 이름을 다 본다(`span.uri`|`span.http.route`, `outcome="SERVER_ERROR"`|`http.response.status_code>=500`). gen-overview 는 커밋된 overview.json 을 그대로 재현하지 못해 JSON 을 직접 고쳤다
- 새 파일: `AGENT.md`, `run-agent-app.ps1`(agent 앱 8083/8093 실행), `grafana/tools/gen-agent-compare.mjs` → `agent-compare.json`(비교 대시보드 uid `drive-agent-compare`)
- 비교용(8093 scrape·variant 라벨·비교 대시보드·run-agent-app.ps1)은 실제 전환 때 뺄 수 있다

## 검증 결과
- 전체 테스트 2936개 실패 0(비동기 수정 전). 수정 뒤 관련 테스트 97개 통과 — **수정 후 전체는 다시 안 돌림**
- 두 앱에 minspec 30 TPS 4분 × 2회: 둘 다 SLO 통과, p95 기존 163ms / agent 152ms
- 메트릭: 이름·라벨 동일. 시계열 수 차이는 기동 후 uri·status 조합 수 차이. 빠진 지표는 `jdbc_query_*`(대시보드 안 씀)
- exemplar: 두 앱 모두 쌓임(기존 1991 / agent 1816, 1시간). 점 → 실제 트레이스는 둘 다 약 10%(tail sampling 10% 때문, 원래부터)
- span: 같은 다운로드 요청 기존 4 / agent 11(Redis MGET, Spring Data 리포지토리, Hibernate SELECT·commit, `S3.GetObject` 클라이언트 span)
- SQL: agent `db.statement` 값은 `?`(리터럴 `1` 까지). `db.connection_string` 에 비밀번호 없음
- 보관 트레이스 수: 21:25 한 분에 기존 183 / agent 195(같은 정책)
- agent 비용: Non-Heap +32MiB, 클래스 +5.9K, 기동 45.5s → 48.4s
- 화면: 기존 APM 개요를 인스턴스 8091 ↔ 8093 으로 바꿔도 모든 패널 정상(헤드리스 Chrome 으로 캡처해 확인)

## 주의 · 남은 일
- **`OTEL_RESOURCE_DISABLED_KEYS=process.command_line,process.executable.path` 필수** — agent 는 명령줄 인자 중 password 만 가리고 S3 secret 등은 그대로 Tempo 에 싣는다
- 비동기 다운로드의 `http.response.body.size` 는 agent 쪽에서 빠진다(span 이 먼저 닫힘). 필요하면 `OTEL_INSTRUMENTATION_HTTP_SERVER_CAPTURE_RESPONSE_HEADERS=content-length` 검토
- Redis span `db.statement` 에 키 이름이 보인다(`drive:bl:<토큰 해시>`) — 값은 안 실림
- agent 는 요청 밖 DB 작업(스케줄러·기동)도 루트 트레이스로 만든다 — tail sampling 10% 로 일부 남는다
- APM 개요의 Tempo 패널(XLog·최근 요청)은 인스턴스로 안 걸러져 비교 중엔 두 앱 트레이스가 섞여 보인다(전환 후엔 무관)
- Tempo TraceQL 메트릭(local-blocks)은 두 앱 비율이 실제와 달라 비교 대시보드에서 뺐다
- 아직 안 한 것: 수정 후 전체 테스트, `.run` 구성에 `-javaagent`·`OTEL_*` 넣기, `DRIVE_OTLP_*` 를 설명하는 문서(README, HOW-IT-WORKS, NOTES, LOCAL-TEST-GUIDE, k6 `run-sweep.ps1`) 정리, 설치·배포(DriveInstaller)에 agent jar·환경변수 반영, 커밋·PR(사용자가 요청할 때만)

## 다시 띄우기
1. 관측 스택(워크트리 설정): `cd C:\intelliJProject\klmin-drive-otel-agent\observability; docker compose --profile loadtest up -d`
2. 기존 앱 8082/8091: main 의 IntelliJ `DriveAPI (loadtest)` 구성
3. agent 앱 8083/8093: `DriveAPI` 에서 `mvn "-Dfrontend.skip=true" -DskipTests package` 후 `powershell -ExecutionPolicy Bypass -File observability\run-agent-app.ps1`
   (`./mvnw` 는 `.mvn/wrapper` 가 없어 안 된다 — `~/.m2/wrapper/dists/apache-maven-3.9.11/.../bin/mvn` 사용)
4. 부하: `docker compose --profile loadtest run --rm --no-deps k6 run -e BASE=http://host.docker.internal:808x/t/perf -e MODE=rate -e RATE=30 -e DURATION=4m /scripts/minspec.js`
   (DB 는 minspec seed — perf 테넌트, `perf0001~1000@perf.test`. read.js 의 `lt-user-*` 계정은 없다)
5. Grafana `http://localhost:3300` — "Drive 관측 비교" 대시보드, 또는 "Drive APM 개요" 에서 인스턴스 전환
6. 메인 설정으로 되돌리기: `cd C:\intelliJProject\klmin-drive\observability; docker compose up -d --no-deps alloy grafana`

Windows Git Bash 메모: docker 에 경로 인자를 줄 때 `MSYS_NO_PATHCONV=1`. Alloy 설정 검사:
`MSYS_NO_PATHCONV=1 docker run --rm -v <alloy 폴더>:/etc/alloy grafana/alloy:v1.10.1 validate /etc/alloy/config.alloy`
