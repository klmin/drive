# [비교 실험] experiment/otel-agent 앱을 OpenTelemetry Java agent 로 띄운다 — 포트 8083(관리 8093)
#   기존 앱(main, 8082/8091)과 같은 부하 테스트 DB·스토리지(docker compose --profile loadtest)를 쓴다. 계정은 docker-compose.yml 의 로컬 테스트 값
#   먼저 빌드: DriveAPI 에서 mvn -Dfrontend.skip=true -DskipTests package  (agent jar 는 target/otel 로 같이 받아진다)
#   실행:     powershell -ExecutionPolicy Bypass -File observability\run-agent-app.ps1
$ErrorActionPreference = 'Stop'
Set-Location (Join-Path $PSScriptRoot '..\DriveAPI')

$jar = Get-ChildItem target\Thinkfree-Drive-*.jar | Sort-Object LastWriteTime -Descending | Select-Object -First 1
if (-not $jar) { throw 'target 에 앱 jar 가 없다 — 먼저 빌드한다' }
if (-not (Test-Path target\otel\opentelemetry-javaagent.jar)) { throw 'target\otel\opentelemetry-javaagent.jar 가 없다 — 먼저 빌드한다' }

# 로그는 기존 앱과 다른 폴더 — Alloy 가 /var/log/drive/agent/** 를 variant="agent" 로 읽는다
$env:LOG_PATH = 'C:/log/drive/agent/backend/drive-server'
$env:ERROR_LOG_PATH = 'C:/log/drive/agent/backend/error/drive-error'

# agent 설정 (observability/AGENT.md)
$env:OTEL_SERVICE_NAME = 'drive-api'
$env:OTEL_RESOURCE_ATTRIBUTES = 'deployment.environment=perf_1,drive.variant=agent'
$env:OTEL_EXPORTER_OTLP_ENDPOINT = 'http://localhost:4318'
$env:OTEL_EXPORTER_OTLP_PROTOCOL = 'http/protobuf'
$env:OTEL_TRACES_EXPORTER = 'otlp'
$env:OTEL_METRICS_EXPORTER = 'none'
$env:OTEL_LOGS_EXPORTER = 'none'
$env:OTEL_INSTRUMENTATION_COMMON_LOGGING_TRACE_ID = 'traceId'
$env:OTEL_INSTRUMENTATION_COMMON_LOGGING_SPAN_ID = 'spanId'
$env:OTEL_RESOURCE_DISABLED_KEYS = 'process.command_line,process.executable.path'

java -javaagent:target/otel/opentelemetry-javaagent.jar `
  '-Dspring.config.import=optional:file:.env[.properties]' `
  -jar $jar.FullName `
  --server.port=8083 --DRIVE_MANAGEMENT_PORT=8093 --DRIVE_WEB_LOG_DIRECTORY=C:/log/drive/agent/web `
  --DRIVE_DATABASE_HOST=localhost --DRIVE_DATABASE_PORT=15440 --DRIVE_DATABASE_NAME=drive_load `
  --DRIVE_DATABASE_USERNAME=drive_load --DRIVE_DATABASE_PASSWORD=drive_load_pw --DRIVE_DATABASE_OPTIONS= `
  --DRIVE_FLYWAY_BASELINE_ON_MIGRATE=false `
  --DRIVE_STORAGE_TYPE=rustfs --DRIVE_STORAGE_ENDPOINT=http://localhost:19010 --DRIVE_STORAGE_REGION=us-east-1 `
  --DRIVE_STORAGE_ACCESS_KEY=drive_load --DRIVE_STORAGE_SECRET_KEY=drive_load_secret `
  --DRIVE_STORAGE_BUCKET_NAME=drive-load --DRIVE_STORAGE_ADMIN_URL= `
  --GOVERNANCE_AUDIT_ENABLED=false --DRIVE_SCHEDULER_BATCH_ENABLED=false --DRIVE_RATE_LIMIT_ENABLED=false `
  --DRIVE_REST_CLIENT_TRACE_ENABLED=false --DRIVE_WEB_LOG_ENABLED=true `
  --decorator.datasource.enabled=false --logging.config=classpath:log/log4j2-server.yml
