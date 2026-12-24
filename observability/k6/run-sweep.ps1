# 최소사양 스윕 — 앱을 지정한 vCPU·힙으로 묶어 띄우고, 도착률(TPS)을 단계별로 올려 SLO 를 지키는 최대 TPS 를 찾는다
#   사용법은 observability/k6/PERF-TEST-RUNBOOK.md §5
#
#   .\run-sweep.ps1 -SweepId 2c-1203                               # 2 vCPU · 힙 2GB · 85,120,145,170 TPS 각 3분
#   .\run-sweep.ps1 -SweepId 4c-1203 -Cpus 4 -HeapMb 3072 -Rates 120,170,240
#
# 하는 일
#   1. 8082 에 다른 앱이 떠 있으면 멈춘다(직접 끄라고 알려 준다). 이 스크립트가 띄운 앱이면 끈다
#   2. loadtest DB·스토리지 컨테이너를 켜고 CPU·메모리 상한을 건다(docker update)
#   3. stowbase_load DB 를 기준 스냅숏(stowbase_load_base)으로 되돌린다. 스냅숏이 없으면 지금 stowbase_load 로 만든다
#   4. StowbaseAPI jar 를 "StowbaseAPI (loadtest)" 와 같은 설정으로 띄운다. JVM 은 -XX:ActiveProcessorCount 로 vCPU 수를 알고,
#      프로세스 CPU affinity 로 논리 CPU 0..(Cpus-1) 만 쓴다. 포트는 8082/8091 이라 Alloy·Grafana 가 그대로 본다
#   5. 워밍업 뒤 단계별로 k6(minspec.js, 고정 도착률)를 돌린다. k6 는 E코어(논리 16-27)에 고정해 앱과 코어가 겹치지 않게 한다.
#      SLO FAIL 이 나오면 직전 PASS 와의 중간값을 한 번 더 재고 끝낸다
#   6. 앱을 끄고 결과를 남긴다
#
# 결과: observability/k6/results/<날짜>-sweep-<SweepId>/
#   summary.md         — 조건·단계별 표·결론·단계별 Grafana 고정 링크 (KPI 자료로 바로 쓴다)
#   <testid>.log/.json — 단계별 k6 요약·handleSummary 원본, app.log — 앱 콘솔
param(
    [Parameter(Mandatory = $true)][string]$SweepId,
    [int]$Cpus = 2,
    [int]$HeapMb = 2048,
    [int[]]$Rates = @(85, 120, 145, 170),
    [string]$Step = '3m',
    [int]$WarmRate = 40,
    [string]$WarmDuration = '2m',
    [string]$Jar = '',                 # 비우면 StowbaseAPI/target 의 가장 최근 jar
    [double]$DbCpus = 4,               # loadtest-db 상한. 0 이면 손대지 않는다
    [int]$DbMemGb = 4,
    [double]$StorageCpus = 2,          # loadtest-storage 상한. 0 이면 손대지 않는다
    [int]$StorageMemGb = 2,
    [switch]$NoReset,                  # DB 를 되돌리지 않고 이어서 잰다
    [switch]$ResetBase,                # 기준 스냅숏을 지금 stowbase_load 로 다시 만든다(다시 시딩한 뒤)
    [switch]$KeepApp,                  # 끝난 뒤 앱을 끄지 않는다
    [string]$Script = (Join-Path $PSScriptRoot 'minspec.js'),
    [string]$Grafana = 'http://localhost:3300',
    [string]$Env = 'perf_1',
    [string]$Note = ''
)
# Windows PowerShell 5.1 은 Stop 일 때 docker·psql 의 stderr 한 줄만으로도 멈춘다 — 실패는 종료 코드로 직접 판단하고 throw 한다
$ErrorActionPreference = 'Continue'
if ($SweepId -notmatch '^[A-Za-z0-9_.-]+$') { throw "SweepId 는 영문·숫자·_ . - 만: $SweepId" }
if ($Cpus -lt 1 -or $Cpus -gt 16) { throw "Cpus 는 1~16 (논리 CPU 0-15 = P코어): $Cpus" }

$repo = Split-Path (Split-Path $PSScriptRoot -Parent) -Parent
$apiDir = Join-Path $repo 'StowbaseAPI'
$outDir = Join-Path $PSScriptRoot ("results\{0}-sweep-{1}" -f (Get-Date -Format 'yyyy-MM-dd'), $SweepId)
if (Test-Path $outDir) { throw "이미 있는 결과 폴더: $outDir (SweepId 를 바꾼다)" }
New-Item -ItemType Directory -Force $outDir | Out-Null

$DbContainer = 'stowbase-observability-loadtest-db-1'
$StorageContainer = 'stowbase-observability-loadtest-storage-1'
$Marker = '-Dstowbase-sweep-api'
$K6Affinity = 0x0FFF0000          # 논리 CPU 16-27 (E코어)
$utf8 = New-Object Text.UTF8Encoding $false

function Write-Step([string]$msg) { Write-Host ("[{0}] {1}" -f (Get-Date -Format 'HH:mm:ss'), $msg) }
function ConvertTo-EpochMs([DateTime]$t) { [long](([DateTimeOffset]$t).ToUnixTimeMilliseconds()) }

function Invoke-Psql([string[]]$Sql, [switch]$Scalar) {
    $a = @('exec', $DbContainer, 'psql', '-q', '-v', 'ON_ERROR_STOP=1', '-U', 'stowbase_load', '-d', 'postgres')
    if ($Scalar) { $a += '-At' }
    foreach ($s in $Sql) { $a += @('-c', $s) }
    $out = & docker @a 2>&1
    if ($LASTEXITCODE -ne 0) { throw "psql 실패: $($Sql -join '; ') → $out" }
    return $out
}

function Get-SweepApp {
    Get-CimInstance Win32_Process -Filter "Name='java.exe'" | Where-Object { $_.CommandLine -like "*$Marker*" }
}

function Stop-SweepApp {
    Get-SweepApp | ForEach-Object { Stop-Process -Id $_.ProcessId -Force -ErrorAction SilentlyContinue }
}

function Get-ApiCpuSeconds {
    # JVM 프로세스 누적 CPU 시간 — Windows 의 process_cpu_usage 는 호스트 전체 코어 기준이라 쓰지 않는다
    try {
        $c = (Invoke-WebRequest -UseBasicParsing -TimeoutSec 5 'http://localhost:8091/actuator/prometheus').Content
        if ($c -is [byte[]]) { $c = [Text.Encoding]::UTF8.GetString($c) }
        $m = $c -split "`n" |
            Where-Object { $_ -like 'process_cpu_time_ns_total*' } | Select-Object -First 1
        return [double]($m -split ' ')[-1] / 1e9
    } catch { return [double]::NaN }
}

# ── 1. 포트 확인 ──
Stop-SweepApp
Start-Sleep 2
$holder = Get-NetTCPConnection -LocalPort 8082 -State Listen -ErrorAction SilentlyContinue | Select-Object -First 1
if ($holder) {
    $cmd = (Get-CimInstance Win32_Process -Filter "ProcessId=$($holder.OwningProcess)").CommandLine
    throw "8082 를 다른 프로세스가 쓰고 있다(PID $($holder.OwningProcess)). IntelliJ 앱 등을 끄고 다시 실행한다.`n  $cmd"
}

# ── 2. 컨테이너 ──
Write-Step "loadtest DB·스토리지 켜기"
docker start $DbContainer $StorageContainer | Out-Null
if ($LASTEXITCODE -ne 0) { throw "컨테이너를 켜지 못했다 — observability 에서 docker compose --profile loadtest up -d loadtest-db loadtest-storage" }
if ($DbCpus -gt 0) { docker update --cpus $DbCpus --memory "${DbMemGb}g" --memory-swap "${DbMemGb}g" $DbContainer | Out-Null }
if ($StorageCpus -gt 0) { docker update --cpus $StorageCpus --memory "${StorageMemGb}g" --memory-swap "${StorageMemGb}g" $StorageContainer | Out-Null }
$deadline = (Get-Date).AddSeconds(60)
do { Start-Sleep 1; docker exec $DbContainer pg_isready -q 2>$null } until ($LASTEXITCODE -eq 0 -or (Get-Date) -gt $deadline)
if ($LASTEXITCODE -ne 0) { throw 'loadtest DB 가 준비되지 않았다' }

# ── 3. DB 되돌리기 ──
function New-BaseSnapshot {
    # stowbase_load 에 붙은 연결(Alloy postgres exporter 등)을 끊고 바로 복사한다 — exporter 가 다시 붙으면 재시도
    for ($i = 1; $i -le 5; $i++) {
        try {
            Invoke-Psql @(
                "SELECT pg_terminate_backend(pid) FROM pg_stat_activity WHERE datname='stowbase_load' AND pid<>pg_backend_pid()",
                'CREATE DATABASE stowbase_load_base TEMPLATE stowbase_load') | Out-Null
            return
        } catch { if ($i -eq 5) { throw }; Start-Sleep 1 }
    }
}
if (-not $NoReset) {
    $hasBase = (Invoke-Psql "SELECT 1 FROM pg_database WHERE datname='stowbase_load_base'" -Scalar) -eq '1'
    if ($ResetBase -and $hasBase) {
        Write-Step '기준 스냅숏 다시 만들기 (stowbase_load → stowbase_load_base)'
        Invoke-Psql 'DROP DATABASE stowbase_load_base WITH (FORCE)' | Out-Null
        $hasBase = $false
    }
    if (-not $hasBase) {
        Write-Step '기준 스냅숏이 없어 지금 stowbase_load 로 만든다 (stowbase_load_base)'
        New-BaseSnapshot
    }
    Write-Step 'stowbase_load 를 기준 스냅숏으로 되돌리기'
    Invoke-Psql @('DROP DATABASE IF EXISTS stowbase_load WITH (FORCE)', 'CREATE DATABASE stowbase_load TEMPLATE stowbase_load_base') | Out-Null
}

# ── 4. 앱 기동 ──
if (-not $Jar) {
    $Jar = (Get-ChildItem (Join-Path $apiDir 'build\libs\Stowbase-*.jar') -ErrorAction SilentlyContinue |
        Sort-Object LastWriteTime -Descending | Select-Object -First 1).FullName
}
if (-not $Jar -or -not (Test-Path $Jar)) { throw "jar 가 없다 — StowbaseAPI 에서 .\gradlew.bat bootJar" }
# 트레이스는 OpenTelemetry Java agent 가 만든다(observability/AGENT.md). 빌드 때 Gradle 이 build/otel 로 받아 둔다
$otelAgent = Join-Path $apiDir 'build\otel\opentelemetry-javaagent.jar'
if (-not (Test-Path $otelAgent)) { throw "OpenTelemetry agent 가 없다 — StowbaseAPI 에서 .\gradlew.bat bootJar" }
$java = if ($env:JAVA_HOME -and (Test-Path "$env:JAVA_HOME\bin\java.exe")) { "$env:JAVA_HOME\bin\java.exe" } else { 'java' }
$commit = (& git -C $repo rev-parse --short HEAD 2>$null)
$jvmArgs = @(
    $Marker,
    "-XX:ActiveProcessorCount=$Cpus", "-Xms${HeapMb}m", "-Xmx${HeapMb}m", '-XX:+UseG1GC',
    "-Xlog:gc*:file=$outDir\gc.log:time,uptime:filecount=2,filesize=20m",
    "`"-javaagent:$otelAgent`"",
    '-Dspring.config.import=optional:file:.env[.properties]'
)
# agent 설정 — 앱 프로세스가 이 셸의 환경변수를 물려받는다. "StowbaseAPI (loadtest)" 실행 구성과 같은 값
$env:OTEL_SERVICE_NAME = 'stowbase-api'
$env:OTEL_RESOURCE_ATTRIBUTES = "deployment.environment=$Env"   # 트레이스 환경 — Alloy 지표·Grafana 링크의 env 와 맞춘다
$env:OTEL_EXPORTER_OTLP_ENDPOINT = 'http://localhost:4318'
$env:OTEL_EXPORTER_OTLP_PROTOCOL = 'http/protobuf'
$env:OTEL_TRACES_EXPORTER = 'otlp'
$env:OTEL_METRICS_EXPORTER = 'none'
$env:OTEL_LOGS_EXPORTER = 'none'
$env:OTEL_INSTRUMENTATION_COMMON_LOGGING_TRACE_ID = 'traceId'
$env:OTEL_INSTRUMENTATION_COMMON_LOGGING_SPAN_ID = 'spanId'
$env:OTEL_RESOURCE_DISABLED_KEYS = 'process.command_line,process.executable.path'   # 필수: 명령줄 인자를 트레이스에 싣지 않는다
# "StowbaseAPI (loadtest)" 실행 구성과 같은 인자. 스케줄러 배치는 끈다 — 물리 삭제가 돌면 DB 를 되돌린 뒤 객체가 없는 파일이 생긴다
$appArgs = @(
    '--server.port=8082', '--STOWBASE_MANAGEMENT_PORT=8091',
    '--STOWBASE_DATABASE_HOST=localhost', '--STOWBASE_DATABASE_PORT=15440', '--STOWBASE_DATABASE_NAME=stowbase_load',
    '--STOWBASE_DATABASE_USERNAME=stowbase_load', '--STOWBASE_DATABASE_PASSWORD=stowbase_load_pw', '--STOWBASE_DATABASE_OPTIONS=',
    '--STOWBASE_FLYWAY_BASELINE_ON_MIGRATE=false',
    '--STOWBASE_STORAGE_TYPE=rustfs', '--STOWBASE_STORAGE_ENDPOINT=http://localhost:19010', '--STOWBASE_STORAGE_REGION=us-east-1',
    '--STOWBASE_STORAGE_ACCESS_KEY=stowbase_load', '--STOWBASE_STORAGE_SECRET_KEY=stowbase_load_secret', '--STOWBASE_STORAGE_BUCKET_NAME=stowbase-load',
    '--STOWBASE_STORAGE_ADMIN_URL=',
    '--GOVERNANCE_AUDIT_ENABLED=false', '--STOWBASE_SCHEDULER_BATCH_ENABLED=false', '--STOWBASE_TENANT_RESOLUTION_MODE=PATH', '--STOWBASE_RATE_LIMIT_ENABLED=false',
    '--STOWBASE_REST_CLIENT_TRACE_ENABLED=false', '--STOWBASE_WEB_LOG_ENABLED=false', '--decorator.datasource.enabled=false',
    '--logging.config=classpath:log/log4j2-server.yml'
)
$appLog = Join-Path $outDir 'app.log'
$mask = [int64][math]::Pow(2, $Cpus) - 1
Write-Step ("앱 기동: {0} vCPU (affinity 0x{1:X}), 힙 {2}MB, {3}" -f $Cpus, $mask, $HeapMb, (Split-Path $Jar -Leaf))
$app = Start-Process $java -ArgumentList ($jvmArgs + @('-jar', "`"$Jar`"") + $appArgs) -WorkingDirectory $apiDir `
    -RedirectStandardOutput $appLog -RedirectStandardError "$appLog.err" -WindowStyle Hidden -PassThru -ErrorAction Stop
# 프로세스 단위 affinity 는 이미 만든 스레드에도 적용된다
$app.ProcessorAffinity = [IntPtr]$mask

$deadline = (Get-Date).AddMinutes(4)
$up = $false
do {
    Start-Sleep 3
    if ($app.HasExited) { break }
    # 200 = UP(DOWN 이면 503 으로 예외). 5.1 은 actuator 응답 타입을 바이트로 돌려줘 본문 문자열 비교를 못 한다
    try { $up = (Invoke-WebRequest -UseBasicParsing -TimeoutSec 3 'http://localhost:8091/actuator/health').StatusCode -eq 200 } catch { }
} until ($up -or (Get-Date) -gt $deadline)
if (-not $up) {
    Stop-SweepApp
    throw "앱 기동 실패 — $appLog 확인"
}
Write-Step '앱 UP'

# ── 5. 단계 실행 ──
function Invoke-Step([string]$TestId, [int]$Rate, [string]$Duration) {
    $log = Join-Path $outDir "$TestId.log"
    $err = "$log.err"
    $env:MODE = 'rate'; $env:RATE = "$Rate"; $env:DURATION = $Duration; $env:LABEL = $TestId
    $env:BASE = 'http://localhost:8082/t/perf'
    $env:OUT = Join-Path $outDir "$TestId.json"
    $env:K6_PROMETHEUS_RW_SERVER_URL = 'http://localhost:9090/api/v1/write'
    $env:K6_PROMETHEUS_RW_TREND_STATS = 'p(95),p(99),avg'
    $env:K6_PROMETHEUS_RW_PUSH_INTERVAL = '5s'
    $kargs = @('run', '--quiet', '--no-color', '-o', 'experimental-prometheus-rw',
        '--tag', "testid=$TestId", '--tag', "spec=${Cpus}vcpu", '--tag', "sweep=$SweepId", "`"$Script`"")
    $started = Get-Date
    Write-Step "▶ $TestId  ($Rate TPS, $Duration)"
    $p = Start-Process 'k6' -ArgumentList $kargs -RedirectStandardOutput $log -RedirectStandardError $err -NoNewWindow -PassThru -ErrorAction Stop
    $null = $p.Handle   # 종료 코드를 읽으려면 핸들을 미리 잡아 둔다
    try { $p.ProcessorAffinity = [IntPtr]$K6Affinity } catch { }
    # setup(사용자 로그인)이 끝난 뒤부터 CPU 를 잰다
    while (-not $p.HasExited -and -not (Select-String -Path $err -Pattern 'users ready' -Quiet -ErrorAction SilentlyContinue)) { Start-Sleep 2 }
    $measured = Get-Date
    $t0 = Get-Date; $c0 = Get-ApiCpuSeconds
    $pg = @()
    while (-not $p.HasExited) {
        Start-Sleep 15
        $s = docker stats --no-stream --format '{{.CPUPerc}}' $DbContainer 2>$null
        if ($s) { $pg += [double]($s.TrimEnd('%')) }
    }
    $p.WaitForExit()
    $ended = Get-Date
    $apiCpu = 100 * ((Get-ApiCpuSeconds) - $c0) / (((Get-Date) - $t0).TotalSeconds * $Cpus)
    $pgAvg = if ($pg.Count) { ($pg | Measure-Object -Average).Average } else { [double]::NaN }

    $text = if (Test-Path $log) { [IO.File]::ReadAllText($log) } else { '' }
    $get = { param($re) $m = [regex]::Match($text, $re); if ($m.Success) { $m.Groups[1].Value } else { '-' } }
    $pq = { param($kind) $m = [regex]::Match($text, "\{$kind\}\s+p50=\S+ p95=(\S+) p99=(\S+)"); if ($m.Success) { "$($m.Groups[1].Value) / $($m.Groups[2].Value)" } else { '-' } }
    $sloLine = ($text -split "`n" | Where-Object { $_ -like '*SLO:*' } | Select-Object -First 1)
    # 지연·에러 SLO 에 더해 목표 도착률을 실제로 처리했는지도 본다 — dropped 가 있거나 실제 TPS 가 목표의 98% 미만이면 FAIL
    # (dropped 는 minspec.js 의 rate 모드 threshold 로도 잡히지만, 요약 줄이 없거나 로그인 실패로 동작이 빠진 경우까지 여기서 막는다)
    $dm = [regex]::Match($text, 'dropped=(\d+)')
    $tm = [regex]::Match($text, 'tps=([\d.]+)')
    $dropOk = $dm.Success -and ([int64]$dm.Groups[1].Value -eq 0)
    $tpsOk = $tm.Success -and ([double]::Parse($tm.Groups[1].Value, [Globalization.CultureInfo]::InvariantCulture) -ge 0.98 * $Rate)
    $pass = ($sloLine -like '*PASS*') -and ($p.ExitCode -eq 0) -and $dropOk -and $tpsOk
    if ($sloLine -and -not ($dropOk -and $tpsOk)) {
        $sloLine = $sloLine.TrimEnd() + "  (처리량 미달: dropped=$(if ($dm.Success) { $dm.Groups[1].Value } else { '?' }), tps=$(if ($tm.Success) { $tm.Groups[1].Value } else { '?' }) / 목표 $Rate)"
    }
    $from = (ConvertTo-EpochMs $started) - 30000
    $to = (ConvertTo-EpochMs $ended) + 30000
    $row = [pscustomobject]@{
        TestId   = $TestId
        Rate     = $Rate
        Tps      = & $get 'tps=([\d.]+)'
        ServerErr = (& $get 'server_err=([\d.]+%)')
        Dropped  = & $get 'dropped=(\d+)'
        NetErr   = & $get 'net_err=(\d+)'
        Light    = & $pq 'kind:light'
        Heavy    = & $pq 'kind:heavy'
        P99      = & $get '\{measured:y\}\s+p50=\S+ p95=\S+ p99=(\S+)'
        ApiCpu   = if ([double]::IsNaN($apiCpu)) { '-' } else { '{0:N0}%' -f $apiCpu }
        PgCpu    = if ([double]::IsNaN($pgAvg)) { '-' } else { '{0:N0}%' -f $pgAvg }
        Pass     = $pass
        Slo      = if ($sloLine) { $sloLine.Trim() } else { "SLO: (요약 없음, k6 종료 코드 $($p.ExitCode))" }
        Link     = "$Grafana/d/stowbase-min-spec/?from=$from&to=$to&var-testid=$TestId&var-env=$Env&var-db=stowbase_load"
        Measured = $measured
        Ended    = $ended
    }
    Write-Step ("  {0}  실제 {1} TPS, 조회 p95/p99 {2}, 무거운 {3}, 에러 {4}, dropped {5}, API CPU {6}, PG CPU {7}" -f `
        $row.Slo, $row.Tps, $row.Light, $row.Heavy, $row.ServerErr, $row.Dropped, $row.ApiCpu, $row.PgCpu)
    return $row
}

$sweepStart = Get-Date
$rows = @()
try {
    $warm = Invoke-Step "$SweepId-warm" ([math]::Min($Rates[0], $WarmRate)) $WarmDuration
    $lastPass = 0
    foreach ($r in $Rates) {
        $row = Invoke-Step "$SweepId-r$r" $r $Step
        $rows += $row
        if ($row.Pass) { $lastPass = $r; continue }
        if ($lastPass -gt 0) {
            $mid = [int](($lastPass + $r) / 2)
            if ($mid -gt $lastPass -and $mid -lt $r) {
                $midRow = Invoke-Step "$SweepId-r$mid" $mid $Step
                $rows += $midRow
                if ($midRow.Pass) { $lastPass = $mid }
            }
        }
        break
    }
} finally {
    if (-not $KeepApp) { Write-Step '앱 끄기'; Stop-SweepApp }
}
$sweepEnd = Get-Date

# ── 6. 결과 ──
$maxPass = ($rows | Where-Object { $_.Pass } | Sort-Object Rate -Descending | Select-Object -First 1)
$firstFail = ($rows | Where-Object { -not $_.Pass } | Sort-Object Rate | Select-Object -First 1)
$verdict = if ($maxPass) { "SLO 를 지킨 최대 도착률: **$($maxPass.Rate) TPS** (실제 $($maxPass.Tps) TPS)" } else { 'SLO 를 지킨 단계 없음 — 더 낮은 Rates 로 다시 잰다' }
if ($firstFail) { $verdict += " / 처음 무너진 단계: $($firstFail.Rate) TPS" }
$dbSpec = if ($DbCpus -gt 0) { "$DbCpus vCPU / ${DbMemGb}GB" } else { '제한 없음' }
$stSpec = if ($StorageCpus -gt 0) { "$StorageCpus vCPU / ${StorageMemGb}GB" } else { '제한 없음' }
$sweepLink = "$Grafana/d/stowbase-min-spec/?from=$((ConvertTo-EpochMs $sweepStart) - 30000)&to=$((ConvertTo-EpochMs $sweepEnd) + 30000)&var-env=$Env&var-db=stowbase_load"

$md = New-Object Text.StringBuilder
[void]$md.AppendLine("# 최소사양 스윕 $SweepId")
[void]$md.AppendLine()
[void]$md.AppendLine($verdict)
[void]$md.AppendLine()
[void]$md.AppendLine('## 조건')
[void]$md.AppendLine()
[void]$md.AppendLine('| 항목 | 값 |')
[void]$md.AppendLine('|---|---|')
[void]$md.AppendLine("| 앱 | $Cpus vCPU (논리 CPU 0-$($Cpus - 1) affinity + ActiveProcessorCount), 힙 ${HeapMb}MB (G1) |")
[void]$md.AppendLine("| 앱 빌드 | $(Split-Path $Jar -Leaf) (klmin-drive $commit) |")
[void]$md.AppendLine("| DB (PostgreSQL 컨테이너) | $dbSpec |")
[void]$md.AppendLine("| 스토리지 (RustFS 컨테이너) | $stSpec |")
[void]$md.AppendLine("| 부하 | k6 고정 도착률(think time 없음), 단계당 $Step, 워밍업 $WarmRate TPS $WarmDuration |")
[void]$md.AppendLine("| 시나리오 | ``$Script`` (실사용 비율로 섞은 조회·검색·업로드·다운로드 등) |")
[void]$md.AppendLine('| SLO | 가벼운 조회 p95 < 1s, 검색·트리 p95 < 2s, 전체 p99 < 3s, 서버 에러율 < 1% |')
[void]$md.AppendLine("| DB 초기 상태 | $(if ($NoReset) { '되돌리지 않음' } else { '기준 스냅숏 stowbase_load_base 에서 복원' }) |")
[void]$md.AppendLine("| 실행 | $($sweepStart.ToString('yyyy-MM-dd HH:mm')) ~ $($sweepEnd.ToString('HH:mm')) |")
[void]$md.AppendLine("| 측정 환경 | 한 PC(i7-14700)에서 코어를 나눠 사양을 흉내 낸 측정. 앱·k6 는 Windows 네이티브, DB·스토리지는 Docker Desktop |")
if ($Note) { [void]$md.AppendLine("| 메모 | $Note |") }
[void]$md.AppendLine()
[void]$md.AppendLine('## 단계별 결과')
[void]$md.AppendLine()
[void]$md.AppendLine('| 목표 TPS | 실제 TPS | 조회 p95 / p99 | 검색·트리 p95 / p99 | 전체 p99 | 서버 에러 | dropped | API CPU (할당 대비) | PG CPU (100%=1코어) | 판정 | Grafana |')
[void]$md.AppendLine('|---|---|---|---|---|---|---|---|---|---|---|')
foreach ($r in $rows) {
    $j = if ($r.Pass) { 'PASS' } else { '**FAIL**' }
    [void]$md.AppendLine("| $($r.Rate) | $($r.Tps) | $($r.Light) | $($r.Heavy) | $($r.P99) | $($r.ServerErr) | $($r.Dropped) | $($r.ApiCpu) | $($r.PgCpu) | $j | [보기]($($r.Link)) |")
}
[void]$md.AppendLine()
[void]$md.AppendLine("- 워밍업 ``$($warm.TestId)``: $($warm.Slo) (판정에 넣지 않음)")
[void]$md.AppendLine("- 스윕 전체 구간: $sweepLink")
[void]$md.AppendLine('- Grafana 링크는 Prometheus 15일·Tempo/Loki 14일 동안 유효하다. KPI 사진은 통과한 최대 단계와 처음 무너진 단계의 "Stowbase 최소사양 측정" 화면을 찍는다')
[void]$md.AppendLine()
[void]$md.AppendLine('## SLO 판정 원문')
[void]$md.AppendLine()
foreach ($r in $rows) { [void]$md.AppendLine("- ``$($r.TestId)``: $($r.Slo)") }
$summary = Join-Path $outDir 'summary.md'
[IO.File]::WriteAllText($summary, $md.ToString(), $utf8)

Write-Host ''
Write-Host $verdict
Write-Host "결과: $summary"
