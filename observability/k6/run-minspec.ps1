# 최소사양 측정 1회 실행 + 그 구간 기록(고정 시간 Grafana 링크·k6 결과·주석)
#   사용법은 observability/k6/PERF-TEST-RUNBOOK.md
#
#   .\run-minspec.ps1 -TestId perf_1-120 -Rate 120 -Duration 3m
#   .\run-minspec.ps1 -TestId perf_1-u500 -Mode users -Vus 500 -Ramp 1m -Duration 4m
#
# 결과: observability/k6/results/<날짜>-<TestId>/
#   run.md        — 언제·무엇을·어떤 조건으로 돌렸는지, 측정 구간 고정 링크, k6 요약
#   summary.json  — k6 handleSummary 결과
#   k6.log        — k6 콘솔 출력 전체
# $env:GRAFANA_TOKEN(서비스 계정 토큰, Editor)이 있으면 Grafana 에 측정 구간 주석(annotation)도 남긴다.
param(
    [Parameter(Mandatory = $true)][string]$TestId,
    [ValidateSet('rate', 'users')][string]$Mode = 'rate',
    [int]$Rate = 120,
    [string]$Duration = '3m',
    [int]$Vus = 500,
    [string]$Ramp = '1m',
    [string]$Base = 'http://localhost:8082/t/perf',
    [string]$Script = (Join-Path $PSScriptRoot 'minspec.js'),
    [string]$Grafana = 'http://localhost:3300',
    [string]$Env = 'perf_1',
    [string]$Note = ''
)
$ErrorActionPreference = 'Stop'

if ($TestId -notmatch '^[A-Za-z0-9_.-]+$') { throw "TestId 는 영문·숫자·_ . - 만: $TestId" }
$outDir = Join-Path $PSScriptRoot ("results\{0}-{1}" -f (Get-Date -Format 'yyyy-MM-dd'), $TestId)
if (Test-Path $outDir) { throw "이미 있는 결과 폴더: $outDir (TestId 를 바꾼다)" }
New-Item -ItemType Directory -Force $outDir | Out-Null
$log = Join-Path $outDir 'k6.log'
$summary = Join-Path $outDir 'summary.json'

# 앱이 떠 있는지 먼저 확인(관리 포트)
try { Invoke-WebRequest -UseBasicParsing -TimeoutSec 5 'http://localhost:8091/actuator/health' | Out-Null }
catch { throw '앱(관리 포트 8091)이 응답하지 않는다 — "StowbaseAPI (loadtest)" 를 먼저 띄운다' }

$env:BASE = $Base; $env:MODE = $Mode; $env:DURATION = $Duration; $env:LABEL = $TestId; $env:OUT = $summary
if ($Mode -eq 'rate') { $env:RATE = "$Rate" } else { $env:VUS = "$Vus"; $env:RAMP = $Ramp }
$env:K6_PROMETHEUS_RW_SERVER_URL = 'http://localhost:9090/api/v1/write'
$env:K6_PROMETHEUS_RW_TREND_STATS = 'p(95),p(99),avg'

$startedAt = Get-Date
Write-Host "k6 시작 $($startedAt.ToString('HH:mm:ss'))  testid=$TestId  결과 $outDir"
# cmd 로 감싸 stderr 를 합친다(PowerShell 5.1 은 네이티브 stderr 를 오류 레코드로 감싼다)
cmd /c "k6 run --no-color -o experimental-prometheus-rw --tag testid=$TestId `"$Script`" 2>&1" | Tee-Object -FilePath $log
$k6Exit = $LASTEXITCODE
$endedAt = Get-Date

# 측정 구간: setup(1,000명 로그인) 끝난 시각 ~ k6 종료. setup 로그가 없으면 k6 시작 시각
$measureFrom = $startedAt
$setupLine = Select-String -Path $log -Pattern 'setup: .* users ready' | Select-Object -First 1
if ($setupLine -and $setupLine.Line -match 'time="([^"]+)"') { $measureFrom = [DateTime]::Parse($Matches[1]) }

function ConvertTo-EpochMs([DateTime]$t) { [long](([DateTimeOffset]$t).ToUnixTimeMilliseconds()) }
$pad = 30000   # 앞뒤 30초 여유(그래프 가장자리·rate 창)
$fromMs = (ConvertTo-EpochMs $startedAt) - $pad
$measureMs = ConvertTo-EpochMs $measureFrom
$toMs = (ConvertTo-EpochMs $endedAt) + $pad
$minSpecUrl = "$Grafana/d/stowbase-min-spec/?from=$fromMs&to=$toMs&var-testid=$TestId&var-env=$Env&var-db=stowbase_load"
$apmUrl = "$Grafana/d/stowbase-apm-overview/?from=$measureMs&to=$toMs&var-env=$Env&refresh="

# Grafana 주석 — 토큰이 있을 때만(익명 Viewer 는 주석을 못 만든다)
$annotation = '토큰 없음 — 건너뜀'
if ($env:GRAFANA_TOKEN) {
    try {
        $body = @{ time = $measureMs; timeEnd = (ConvertTo-EpochMs $endedAt); tags = @('k6', $TestId); text = "k6 $TestId ($Mode $Rate/$Vus, $Duration) $Note" } | ConvertTo-Json
        Invoke-RestMethod -Method Post -Uri "$Grafana/api/annotations" -Headers @{ Authorization = "Bearer $($env:GRAFANA_TOKEN)" } -ContentType 'application/json; charset=utf-8' -Body ([Text.Encoding]::UTF8.GetBytes($body)) | Out-Null
        $annotation = "남김(tags: k6, $TestId)"
    } catch { $annotation = "실패: $($_.Exception.Message)" }
}

$resultLines = (Select-String -Path $log -Pattern '^(== |  http_req_duration)' | ForEach-Object { $_.Line }) -join "`n"
$load = if ($Mode -eq 'rate') { "rate $Rate/s" } else { "users $Vus (ramp $Ramp)" }
@"
# k6 $TestId

| 항목 | 값 |
|---|---|
| 시나리오 | ``$Script`` |
| 부하 | $load, $Duration |
| 대상 | $Base (env=$Env) |
| k6 시작 | $($startedAt.ToString('yyyy-MM-dd HH:mm:ss')) |
| 측정 시작(setup 끝) | $($measureFrom.ToString('yyyy-MM-dd HH:mm:ss')) |
| 종료 | $($endedAt.ToString('yyyy-MM-dd HH:mm:ss')) |
| k6 종료 코드 | $k6Exit (0 = 임계값 통과) |
| Grafana 주석 | $annotation |
| 메모 | $Note |

## 이 구간 고정 링크 (Prometheus 15일·Tempo/Loki 14일 동안 유효)
- Stowbase 최소사양 측정: $minSpecUrl
- Stowbase APM 개요(측정 구간): $apmUrl

## k6 요약
``````
$resultLines
``````
"@ | Out-File -Encoding utf8 (Join-Path $outDir 'run.md')

Write-Host ''
Write-Host "기록: $(Join-Path $outDir 'run.md')"
Write-Host "최소사양: $minSpecUrl"
Write-Host "APM 개요: $apmUrl"
exit $k6Exit
