// [비교 실험] Micrometer Tracing(기존) 앱 vs OpenTelemetry Java agent 앱을 한 화면에 나란히 놓는 대시보드를 만든다.
//   node observability/grafana/tools/gen-agent-compare.mjs  →  provisioning/dashboards/json/agent-compare.json
//
// 두 앱을 같은 Prometheus·Tempo·Loki 로 보낸다. 구분:
//   메트릭·로그: Alloy 가 agent 앱에만 variant="agent" 라벨을 붙인다 → 기존 앱은 라벨이 없어 "micrometer" 로 바꿔 보여 준다
//   트레이스  : agent 앱은 resource.drive.variant="agent"(OTEL_RESOURCE_ATTRIBUTES), 기존 앱 요청 span 에는 Micrometer 의 span.outcome 이 있다
import { writeFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';

const OUT = join(dirname(fileURLToPath(import.meta.url)), '../provisioning/dashboards/json/agent-compare.json');

const PROM = { type: 'prometheus', uid: 'prometheus' };
const TEMPO = { type: 'tempo', uid: 'tempo' };
const LOKI = { type: 'loki', uid: 'loki' };

const SEL = 'job="drive-api", env=~"$env"';
// API 경로에 {resourceSeq} 같은 정규식 문자가 있어 ${route:regex}(이스케이프)로 넣는다
const HTTP = SEL + ', uri=~`${route:regex}`, uri!~"/actuator.*"';
// sum by (variant) 결과에서 라벨 없는(기존) 쪽 이름을 붙인다
const v = (expr) => `label_replace(${expr}, "variant", "micrometer", "variant", "")`;

const AGENT_TRACE = 'resource.drive.variant="agent"';
const BASE_TRACE = 'span.outcome != nil';
const ROUTE = '(span.uri=~`${route:regex}` || span.http.route=~`${route:regex}`)';
const COMMON_TRACE = 'resource.service.name="drive-api" && resource.deployment.environment=~"${env:regex}" && kind=server';

const COLORS = {
  matcher: (name, color) => ({
    matcher: { id: 'byName', options: name },
    properties: [{ id: 'color', value: { mode: 'fixed', fixedColor: color } }],
  }),
};
const VARIANT_COLORS = [COLORS.matcher('micrometer', 'blue'), COLORS.matcher('agent', 'orange')];

let id = 1;
let y = 0;
const panels = [];

function row(title) {
  panels.push({ type: 'row', title, id: id++, collapsed: false, gridPos: { h: 1, w: 24, x: 0, y }, panels: [] });
  y += 1;
}

// 한 줄에 여러 패널을 같은 높이로 놓는다
function line(h, items) {
  let x = 0;
  for (const item of items) {
    panels.push({ ...item, id: id++, gridPos: { h, w: item.w, x, y } });
    delete panels[panels.length - 1].w;
    x += item.w;
  }
  y += h;
}

function ts(title, w, targets, unit, extra = {}) {
  return {
    type: 'timeseries', title, w, datasource: PROM,
    targets: targets.map((t, i) => ({ refId: String.fromCharCode(65 + i), datasource: PROM, range: true, legendFormat: '{{variant}}', ...t })),
    fieldConfig: {
      defaults: { unit, custom: { lineWidth: 2, fillOpacity: 5, showPoints: 'never' } },
      overrides: VARIANT_COLORS,
    },
    options: { legend: { displayMode: 'table', placement: 'bottom', calcs: ['mean', 'max', 'lastNotNull'] }, tooltip: { mode: 'multi', sort: 'desc' } },
    ...extra,
  };
}

function stat(title, w, expr, unit, description) {
  return {
    type: 'stat', title, w, datasource: PROM, description,
    targets: [{ refId: 'A', datasource: PROM, expr, legendFormat: '{{variant}}', instant: true }],
    fieldConfig: { defaults: { unit, decimals: 1 }, overrides: VARIANT_COLORS },
    options: { reduceOptions: { calcs: ['lastNotNull'] }, colorMode: 'value', graphMode: 'none', textMode: 'value_and_name' },
  };
}

function traceTable(title, w, query, tableType = 'traces', description) {
  return {
    type: 'table', title, w, datasource: TEMPO, description,
    targets: [{ refId: 'A', datasource: TEMPO, queryType: 'traceql', query, limit: 30, tableType, spss: 10 }],
    options: { showHeader: true },
  };
}

function logs(title, w, expr) {
  return {
    type: 'logs', title, w, datasource: LOKI,
    targets: [{ refId: 'A', datasource: LOKI, expr }],
    options: { showTime: true, wrapLogMessage: false, sortOrder: 'Descending', enableLogDetails: true },
  };
}

// ───────────── 1. 메트릭은 같다 ─────────────
row('메트릭 — 두 앱 모두 Micrometer 가 만든다(같은 이름·같은 라벨). 파랑 = 기존(Micrometer Tracing), 주황 = OpenTelemetry agent');
line(8, [
  ts('초당 요청수', 6, [{ expr: v(`sum by (variant) (rate(http_server_requests_seconds_count{${HTTP}}[$__rate_interval]))`) }], 'reqps'),
  ts('p95 응답시간 (점 = exemplar → 트레이스)', 6, [{ expr: v(`histogram_quantile(0.95, sum by (le, variant) (rate(http_server_requests_seconds_bucket{${HTTP}}[$__rate_interval])))`), exemplar: true }], 's'),
  ts('5xx 비율', 6, [{ expr: v(`sum by (variant) (rate(http_server_requests_seconds_count{${HTTP}, status=~"5.."}[$__rate_interval])) / clamp_min(sum by (variant) (rate(http_server_requests_seconds_count{${HTTP}}[$__rate_interval])), 1e-9)`) }], 'percentunit', { fieldConfig: { defaults: { unit: 'percentunit', min: 0, softMax: 0.01, custom: { lineWidth: 2, fillOpacity: 5, showPoints: 'never' } }, overrides: VARIANT_COLORS } }),
  stat('Prometheus 시계열 수', 6, v(`count by (variant) ({${SEL}})`), 'short',
    '앱이 내보내는 메트릭 시계열 개수(agent 의 OTEL_METRICS_EXPORTER=none 이라 Micrometer 것만). http_server_requests 는 기동 뒤 나온 uri·status 조합만큼 생겨 오래 떠 있던 쪽이 많다. 기존 앱에만 있는 jdbc_query_* 는 빠진 datasource-micrometer 지표(대시보드에서 안 씀)'),
]);

// ───────────── 2. agent 비용 ─────────────
row('agent 비용 — 같은 부하에서 CPU·메모리·스레드·클래스·기동 시간');
line(8, [
  ts('CPU (코어)', 6, [{ expr: v(`sum by (variant) (rate(process_cpu_time_ns_total{${SEL}}[$__rate_interval])) / 1e9`) }], 'short'),
  ts('힙 사용', 6, [{ expr: v(`sum by (variant) (jvm_memory_used_bytes{${SEL}, area="heap"})`) }], 'bytes'),
  ts('메모리 할당 속도', 6, [{ expr: v(`sum by (variant) (rate(jvm_gc_memory_allocated_bytes_total{${SEL}}[$__rate_interval]))`) }], 'Bps'),
  ts('GC 멈춤 (초당)', 6, [{ expr: v(`sum by (variant) (rate(jvm_gc_pause_seconds_sum{${SEL}}[$__rate_interval]))`) }], 's'),
]);
line(5, [
  stat('라이브 스레드', 6, v(`sum by (variant) (jvm_threads_live_threads{${SEL}})`), 'short', 'agent 는 span 내보내기(BatchSpanProcessor)·OTLP 전송 스레드가 몇 개 더 있다'),
  stat('로드된 클래스', 6, v(`sum by (variant) (jvm_classes_loaded_classes{${SEL}})`), 'short', 'agent 의 계측 클래스가 더해진다'),
  stat('Non-Heap 사용', 6, v(`sum by (variant) (jvm_memory_used_bytes{${SEL}, area="nonheap"})`), 'bytes', 'Metaspace·코드 캐시 — 바이트코드 변환 때문에 agent 쪽이 크다'),
  stat('기동 시간', 6, v(`max by (variant) (application_started_time_seconds{${SEL}})`), 's', 'Spring 컨텍스트가 뜨기까지 걸린 시간 — agent 는 클래스 변환 때문에 길어진다'),
]);

// ───────────── 3. 트레이스 ─────────────
row('트레이스 — 같은 API 를 나란히. agent 쪽에는 Redis·Spring Data 리포지토리·Hibernate·S3 클라이언트 span 이 더 있다 (traceID 를 누르면 펼쳐진다)');
line(7, [
  {
    type: 'text', title: '같은 요청의 span 구성 (2026-12-03 측정, minspec 30 TPS)', w: 24,
    options: {
      mode: 'markdown',
      content: [
        '| 요청 | 기존 | agent | agent 에만 있는 것 |',
        '|---|---|---|---|',
        '| GET /resources/tree | 3 | 8 | Redis MGET, `UserJpaRepository.*`, Hibernate SELECT·`Transaction.commit` |',
        '| GET /files/{id}/download | 4 | 11 | 위 + `S3.GetObject` (CLIENT, `url.full`·`aws.request_id`) |',
        '| 평균 (보관된 요청 트레이스) | ≈4 | ≈10~12 | |',
        '| 보관된 요청 트레이스 (21:25 한 분, tail sampling 후) | 183 | 195 | 같은 정책(에러·느린 요청 전부 + 10%) |',
        '',
        '**이름 차이** — 요청 span: `http get /api/..` → `GET /api/..`, `uri`·`outcome`·`status` → `http.route`·`http.response.status_code`, SQL: `query` + `jdbc.query[0]` → `SELECT drive_load` + `db.statement`(값은 `?`).',
      ].join('\n'),
    },
  },
]);
line(10, [
  traceTable('agent — 최근 요청', 12, `{${COMMON_TRACE} && ${AGENT_TRACE} && ${ROUTE}}`),
  traceTable('기존 — 최근 요청', 12, `{${COMMON_TRACE} && ${BASE_TRACE} && ${ROUTE}}`),
]);
line(10, [
  traceTable('agent 에만 있는 span — Redis·S3·Spring Data', 12,
    `{resource.drive.variant="agent" && (span.db.system="redis" || span.rpc.service="S3" || instrumentation:name=~".*spring-data.*")}`, 'spans',
    '기존 앱은 Redis 호출·리포지토리 메서드 span 이 없다(S3 는 기존에도 직접 만든 "s3 get-object" 가 있다)'),
  traceTable('느린 요청 (1초 이상) — 두 앱', 12,
    `{${COMMON_TRACE} && ${ROUTE} && duration > 1s}`, 'traces'),
]);

// 트레이스 두 개를 나란히 펼친다 — 위 표의 traceID 를 위쪽 칸(agent 트레이스 · 기존 트레이스)에 붙여 넣는다
function tracePanel(title, w, variable) {
  return {
    type: 'traces', title, w, datasource: TEMPO,
    targets: [{ refId: 'A', datasource: TEMPO, queryType: 'traceql', query: '${' + variable + '}', limit: 1 }],
    options: {},
  };
}
line(22, [
  tracePanel('agent 트레이스 펼치기 (위쪽 "agent 트레이스" 칸에 traceID)', 12, 'agentTrace'),
  tracePanel('기존 트레이스 펼치기 (위쪽 "기존 트레이스" 칸에 traceID)', 12, 'baseTrace'),
]);

// ───────────── 4. 로그 ─────────────
row('로그 — 둘 다 파일 → Alloy → Loki 그대로. agent 앱 로그에도 trace_id 가 찍힌다(agent 가 MDC 에 넣는다)');
line(7, [
  {
    type: 'timeseries', title: '로그 줄 수 (초당)', w: 8, datasource: LOKI,
    targets: [{ refId: 'A', datasource: LOKI, expr: `label_replace(sum by (variant) (rate({service_name="drive-api", env=~"$env"}[$__auto])), "variant", "micrometer", "variant", "")`, legendFormat: '{{variant}}' }],
    fieldConfig: { defaults: { unit: 'short', custom: { lineWidth: 2, fillOpacity: 5, showPoints: 'never' } }, overrides: VARIANT_COLORS },
    options: { legend: { displayMode: 'list', placement: 'bottom' }, tooltip: { mode: 'multi' } },
  },
  {
    type: 'timeseries', title: 'trace_id 가 붙은 로그 비율', w: 8, datasource: LOKI,
    targets: [{
      refId: 'A', datasource: LOKI, legendFormat: '{{variant}}',
      expr: `label_replace(sum by (variant) (rate({service_name="drive-api", env=~"$env"} | trace_id != "" [$__auto])) / sum by (variant) (rate({service_name="drive-api", env=~"$env"}[$__auto])), "variant", "micrometer", "variant", "")`,
    }],
    fieldConfig: { defaults: { unit: 'percentunit', min: 0, max: 1, custom: { lineWidth: 2, fillOpacity: 5, showPoints: 'never' } }, overrides: VARIANT_COLORS },
    options: { legend: { displayMode: 'list', placement: 'bottom' }, tooltip: { mode: 'multi' } },
  },
  {
    type: 'timeseries', title: 'WARN·ERROR 로그 (초당)', w: 8, datasource: LOKI,
    targets: [{ refId: 'A', datasource: LOKI, legendFormat: '{{variant}}', expr: `label_replace(sum by (variant) (rate({service_name="drive-api", env=~"$env", level=~"WARN|ERROR"}[$__auto])), "variant", "micrometer", "variant", "")` }],
    fieldConfig: { defaults: { unit: 'short', custom: { lineWidth: 2, fillOpacity: 5, showPoints: 'never' } }, overrides: VARIANT_COLORS },
    options: { legend: { displayMode: 'list', placement: 'bottom' }, tooltip: { mode: 'multi' } },
  },
]);
line(10, [
  logs('agent 앱 액세스 로그 (마지막 칸 = traceId)', 12, `{service_name="drive-api-access", env=~"$env", variant="agent"}`),
  logs('기존 앱 액세스 로그', 12, `{service_name="drive-api-access", env=~"$env", variant=""}`),
]);
line(10, [
  logs('agent 앱 로그 (trace_id 를 누르면 트레이스)', 12, `{service_name="drive-api", env=~"$env", variant="agent"}`),
  logs('기존 앱 로그', 12, `{service_name="drive-api", env=~"$env", variant=""}`),
]);

const dashboard = {
  uid: 'drive-agent-compare',
  title: 'Drive 관측 비교 — Micrometer Tracing vs OpenTelemetry agent',
  description: '[비교 실험] 같은 부하를 두 앱에 주고 메트릭·트레이스·로그를 나란히 본다. observability/AGENT.md',
  tags: ['drive', 'experiment', 'otel-agent'],
  timezone: 'browser',
  refresh: '30s',
  time: { from: 'now-30m', to: 'now' },
  schemaVersion: 41,
  editable: true,
  templating: {
    list: [
      {
        name: 'env', label: '환경', type: 'query', datasource: PROM,
        query: { query: 'label_values(up{job="drive-api"}, env)', refId: 'env' },
        refresh: 2, includeAll: true, allValue: '.*', multi: false,
        current: { text: 'All', value: '$__all' },
      },
      {
        name: 'route', label: 'API', type: 'query', datasource: PROM,
        query: { query: 'label_values(http_server_requests_seconds_count{job="drive-api", uri!~"/actuator.*"}, uri)', refId: 'route' },
        refresh: 2, includeAll: true, allValue: '.*', multi: false, sort: 1,
        current: { text: 'All', value: '$__all' },
      },
      { name: 'agentTrace', label: 'agent 트레이스', type: 'textbox', query: '', current: { text: '', value: '' } },
      { name: 'baseTrace', label: '기존 트레이스', type: 'textbox', query: '', current: { text: '', value: '' } },
    ],
  },
  panels,
};

writeFileSync(OUT, JSON.stringify(dashboard, null, 2) + '\n');
console.log(`wrote ${OUT} (${panels.length} panels)`);
