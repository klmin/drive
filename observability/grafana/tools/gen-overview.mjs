// Drive APM 대시보드 생성기 — node gen-overview.mjs <출력 경로>
import { writeFileSync } from 'node:fs';

const PROM = { type: 'prometheus', uid: 'prometheus' };
const LOKI = { type: 'loki', uid: 'loki' };
const TEMPO = { type: 'tempo', uid: 'tempo' };

// 공통 선택자
const S = 'job="drive-api", env=~"$env", instance=~"$instance"';
// API 필터는 백틱(raw string)으로 감싼다 — :regex 가 '/' 를 '\/' 로 바꾸는데, 큰따옴표 문자열은 '\/' 를 parse error 로 거부한다
const H = `${S}, uri=~\`\${uri:regex}\`, uri!~"/actuator.*"`;           // HTTP 요청(액추에이터 제외, API 필터 적용)
const HA = `${S}, uri!~"/actuator.*"`;                                 // HTTP 요청(API 필터 무시 — 표·Top 10용)
const PG = 'job=~"postgres|postgres-loadtest", server=~"$pg"';
// 선택 구간 증가량(표·Top 10). increase() 는 구간 안에서 처음 생긴 시리즈의 첫 값을 세지 않는다 —
//   부하 테스트 중 처음 난 5xx(새 status 라벨)가 0 으로 나와 "5xx 많은 API" 가 비던 원인. 구간 시작 때 없던 시리즈는 현재 값 전체를 쓴다
const rangeInc = (sel, by) => {
  const m = `http_server_requests_seconds_count{${sel}}`;
  return `sum by (${by}) ((${m} unless ${m} offset $__range) or increase(${m}[$__range]))`;
};
// Tempo: 단일 API 는 정확히 일치, 전체(.*)면 조건 무시 — uri 에 {} ** 가 있어 정규식으로 넣을 수 없다
const TQ = `resource.service.name="drive-api" && resource.deployment.environment=~"\${env:regex}" && kind=server && (span.uri="$uri" || span.http.route="$uri" || "$uri"=".*")`;
// 에러 요청: span 상태 ERROR(처리 안 된 예외) 또는 outcome=SERVER_ERROR(@ExceptionHandler 가 5xx 로 바꾼 경우 — 이때 server span 상태는 비어 있다).
//   Alloy tail 샘플링도 같은 두 조건(status_code ERROR, outcome SERVER_ERROR)으로 남긴다
const TQ_ERR = `${TQ} && (status=error || span.outcome="SERVER_ERROR" || span.http.response.status_code>=500)`;

let id = 1;
let y = 0;
const panels = [];

function row(title) {
  panels.push({ type: 'row', title, id: id++, collapsed: false, gridPos: { h: 1, w: 24, x: 0, y }, panels: [] });
  y += 1;
}
// 접힌 행: 안쪽 패널은 row.panels 에 넣고, 펼쳤을 때 위치(y)는 행 바로 아래
function collapsedRow(title, h, items) {
  const r = { type: 'row', title, id: id++, collapsed: true, gridPos: { h: 1, w: 24, x: 0, y }, panels: [] };
  let x = 0;
  for (const [p, w] of items) {
    p.id = id++;
    p.gridPos = { h, w, x, y: y + 1 };
    r.panels.push(p);
    x += w;
  }
  panels.push(r);
  y += 1;
}
// 한 줄에 패널 배치: items = [[panel, w], ...], h = 높이
function line(h, items) {
  let x = 0;
  for (const [p, w] of items) {
    p.id = id++;
    p.gridPos = { h, w, x, y };
    panels.push(p);
    x += w;
  }
  y += h;
}
const prom = (expr, legend = '', extra = {}) => ({ refId: '', datasource: PROM, expr, legendFormat: legend, range: true, ...extra });
function refs(targets) {
  return targets.map((t, i) => ({ ...t, refId: String.fromCharCode(65 + i) }));
}

function stat(title, expr, unit, steps, description) {
  return {
    type: 'stat', title, description, datasource: PROM,
    targets: refs([prom(expr)]),
    fieldConfig: {
      defaults: {
        unit, decimals: unit === 'none' ? 0 : 2, noValue: '-',
        color: { mode: 'thresholds' },
        thresholds: { mode: 'absolute', steps: steps.map(([color, value]) => ({ color, value })) },
      },
      overrides: [],
    },
    options: { reduceOptions: { calcs: ['lastNotNull'], fields: '', values: false }, colorMode: 'background', graphMode: 'area', textMode: 'value', justifyMode: 'center' },
  };
}

function ts(title, targets, unit, opts = {}) {
  return {
    type: 'timeseries', title, description: opts.description, datasource: PROM,
    targets: refs(targets),
    fieldConfig: {
      defaults: {
        unit, min: opts.min,
        custom: { lineWidth: 1, fillOpacity: opts.fill ?? 10, showPoints: 'never', stacking: { mode: opts.stack ? 'normal' : 'none', group: 'A' }, drawStyle: opts.bars ? 'bars' : 'line' },
      },
      overrides: opts.overrides ?? [],
    },
    options: {
      legend: { displayMode: 'table', placement: 'bottom', calcs: ['mean', 'max', 'lastNotNull'] },
      tooltip: { mode: 'multi', sort: 'desc' },
    },
  };
}

// 막대 이름은 displayName 으로 고정한다 — 시리즈가 하나뿐이면 bargauge 가 legendFormat 이름을 숨기고 숫자만 보여 준다
//   (예: 5xx 가 한 API 에서만 나면 "9" 만 보이고 어느 API 인지 안 나온다)
const legendToDisplayName = (legend) => legend.replace(/\{\{\s*(\w+)\s*\}\}/g, '${__field.labels.$1}');
function bar(title, expr, legend, unit) {
  return {
    type: 'bargauge', title, datasource: PROM,
    targets: refs([prom(expr, legend, { range: false, instant: true })]),
    fieldConfig: { defaults: { unit, displayName: legendToDisplayName(legend), color: { mode: 'continuous-BlYlRd' }, thresholds: { mode: 'absolute', steps: [{ color: 'blue', value: null }] } }, overrides: [] },
    options: { orientation: 'horizontal', displayMode: 'gradient', showUnfilled: true, valueMode: 'color', namePlacement: 'top', sizing: 'auto', reduceOptions: { calcs: ['lastNotNull'], fields: '', values: false } },
  };
}

function traceTable(title, query, limit = 20) {
  return {
    type: 'table', title, datasource: TEMPO,
    targets: [{ refId: 'A', datasource: TEMPO, queryType: 'traceql', query, limit, tableType: 'traces' }],
    fieldConfig: { defaults: {}, overrides: [traceIdColumnLink] },
    options: { showHeader: true },
  };
}

function logs(title, expr) {
  return {
    type: 'logs', title, datasource: LOKI,
    targets: [{ refId: 'A', datasource: LOKI, expr, queryType: 'range' }],
    options: { showTime: true, wrapLogMessage: true, sortOrder: 'Descending', enableLogDetails: true, prettifyLogMessage: false, dedupStrategy: 'none' },
  };
}

// 점·행을 누르면 같은 대시보드를 traceId 변수만 바꿔 다시 연다 → XLog 아래 "트레이스 상세" 패널에 그 트레이스가 뜬다.
//   Explore 로 보내면 Viewer(익명 포함)는 권한이 없어 홈으로 튕긴다.
const DASH_VARS = '${__url_time_range}&${env:queryparam}&${instance:queryparam}&${uri:queryparam}&${pg:queryparam}&${search:queryparam}';
const traceLink = {
  title: '트레이스 상세 보기 (아래 패널)',
  url: `/d/drive-apm-overview/?${DASH_VARS}&var-traceId=\${__data.fields.traceID}`,
};
// Tempo 표의 traceID 열은 기본 링크가 Explore 라서 같은 링크로 바꾼다
const traceIdColumnLink = { matcher: { id: 'byName', options: 'traceID' }, properties: [{ id: 'links', value: [traceLink] }] };

// ───────────────────────── 개요 ─────────────────────────
row('개요');
line(4, [
  [stat('초당 요청수', `sum(rate(http_server_requests_seconds_count{${H}}[$__rate_interval]))`, 'reqps', [['green', null]]), 3],
  [stat('5xx 비율', `(sum(rate(http_server_requests_seconds_count{${H}, status=~"5.."}[$__rate_interval])) or vector(0)) / clamp_min(sum(rate(http_server_requests_seconds_count{${H}}[$__rate_interval])), 1e-9)`, 'percentunit', [['green', null], ['orange', 0.01], ['red', 0.05]]), 3],
  [stat('p95 응답시간', `histogram_quantile(0.95, sum by (le) (rate(http_server_requests_seconds_bucket{${H}}[$__rate_interval])))`, 's', [['green', null], ['orange', 0.5], ['red', 1]]), 3],
  [stat('p99 응답시간', `histogram_quantile(0.99, sum by (le) (rate(http_server_requests_seconds_bucket{${H}}[$__rate_interval])))`, 's', [['green', null], ['orange', 1], ['red', 3]]), 3],
  [stat('처리 중 요청', `sum(http_server_requests_active_seconds_gcount{${S}})`, 'none', [['green', null], ['orange', 50], ['red', 150]], '지금 서버 안에서 처리되고 있는 요청 수(동시 처리량)'), 3],
  [stat('CPU (앱 / 할당 코어)', `sum(rate(process_cpu_time_ns_total{${S}}[$__rate_interval])) / 1e9 / sum(system_cpu_count{${S}})`, 'percentunit', [['green', null], ['orange', 0.7], ['red', 0.85]], '앱 프로세스 CPU 시간 ÷ JVM 이 보는 코어 수. Windows 의 process_cpu_usage 는 호스트 전체 코어 기준이라 쓰지 않는다'), 3],
  [stat('힙 (GC 후)', `max(jvm_memory_usage_after_gc{${S}, area="heap", pool="long-lived"})`, 'percentunit', [['green', null], ['orange', 0.7], ['red', 0.85]], 'GC 직후 남은 Old 영역 비율 — 계속 오르면 메모리 누수·힙 부족'), 3],
  [stat('DB 커넥션 대기', `sum(hikaricp_connections_pending{${S}})`, 'none', [['green', null], ['orange', 1], ['red', 10]], 'Hikari 풀에서 커넥션을 기다리는 스레드 수 — 0 이 아니면 DB 커넥션이 병목'), 3],
]);

// ───────────────────────── XLog ─────────────────────────
// Tempo 결과 프레임: traceID·traceService·traceName(문자) + startTime(시간) + traceDuration(숫자, ms).
//   - 필드마다 표시 이름("Start time", "Duration")이 붙어 이름 거르기 변환은 쓰지 않는다 → 시간 필드를 x, 숫자 필드를 y 로 고른다
//   - Tempo 는 결과 프레임 refId 를 전부 "traces" 로 돌려주고 같은 패널의 다음 결과가 앞 결과를 덮어쓴다 → 패널 하나에 Tempo 쿼리 하나
//   - pluginVersion 이 없으면 Grafana 가 옛 xychart(v1) 설정으로 보고 변환해 망가뜨린다
function xlog(title, description, query, colorCfg, extraCustom = {}) {
  return {
    type: 'xychart', pluginVersion: '12.1.1', title, description, datasource: TEMPO,
    targets: [{ refId: 'A', datasource: TEMPO, queryType: 'traceql', limit: 1000, tableType: 'traces', query }],
    fieldConfig: {
      defaults: {
        custom: { show: 'points', pointSize: { fixed: 5 }, fillOpacity: 70, axisPlacement: 'auto', scaleDistribution: { type: 'linear' }, ...extraCustom },
        unit: 'ms', min: 0, ...colorCfg,
        links: [traceLink],
      },
      overrides: [
        { matcher: { id: 'byType', options: 'time' }, properties: [{ id: 'displayName', value: '시각' }] },
        // 트레이스 안 span 목록(중첩 프레임) — 툴팁에 [object Object] 로 보여서 숨긴다
        { matcher: { id: 'byType', options: 'nestedFrames' }, properties: [{ id: 'custom.hideFrom', value: { tooltip: true, viz: true, legend: true } }] },
      ],
    },
    options: {
      mapping: 'manual',
      series: [{ frame: { matcher: { id: 'byIndex', options: 0 } }, x: { matcher: { id: 'byType', options: 'time' } }, y: { matcher: { id: 'byType', options: 'number' } },
        ...(colorCfg.color.mode === 'thresholds' ? { color: { matcher: { id: 'byType', options: 'number' } } } : {}), name: { fixed: '응답시간' } }],
      legend: { showLegend: false, displayMode: 'list', placement: 'bottom' },
      tooltip: { mode: 'single', sort: 'none' },
    },
  };
}
row('XLog — 점 = 요청 1건(파랑 1초 미만·주황 1~3초·빨강 3초 이상), 점 클릭 → 트레이스');
line(12, [[xlog('응답시간 분포 (XLog · Tempo 샘플)',
  'Tempo 에 남은 요청을 점으로 찍는다. 느릴수록 색이 바뀐다(1초·3초 기준). Alloy tail 샘플링 때문에 정상 요청은 10%, 에러·1초 이상 요청은 전부 보인다. 쿼리당 최대 1000건이라 부하 테스트 중에는 시간 범위를 5~15분으로 줄인다. 전체 요청 분포는 오른쪽 히트맵을 본다.',
  `{${TQ}}`,
  { color: { mode: 'thresholds' }, thresholds: { mode: 'absolute', steps: [{ color: '#5794F2', value: null }, { color: '#FF9830', value: 1000 }, { color: '#F2495C', value: 3000 }] } }), 14], [{
  type: 'heatmap', title: '응답시간 히트맵 (전체 요청 · 점 = exemplar → 트레이스)', datasource: PROM,
  description: '샘플링 없이 모든 요청의 응답시간 분포. 진할수록 그 구간 요청이 많다. 위에 찍힌 점(exemplar)에 마우스를 올리면 그 요청의 트레이스로 갈 수 있다.',
  targets: [{ refId: 'A', datasource: PROM, expr: `sum by (le) (increase(http_server_requests_seconds_bucket{${H}}[$__rate_interval]))`, format: 'heatmap', legendFormat: '{{le}}', range: true, exemplar: true }],
  fieldConfig: { defaults: {}, overrides: [] },
  options: {
    calculate: false,
    yAxis: { unit: 's', axisPlacement: 'left' },
    rowsFrame: { layout: 'auto' },
    color: { mode: 'scheme', scheme: 'Oranges', scale: 'exponential', exponent: 0.5, fill: 'dark-orange', reverse: false, steps: 64 },
    cellGap: 1,
    filterValues: { le: 1e-9 },
    exemplars: { color: 'rgba(87,148,242,0.9)' },
    tooltip: { mode: 'single', yHistogram: true, showColorScale: false },
    legend: { show: true },
  },
}, 10]]);
line(7, [[xlog('에러 요청 (XLog · Tempo · 전부 보관)',
  '처리되지 않은 예외(span 상태 ERROR)·5xx 요청만 빨간 점으로. 에러 트레이스는 Alloy 가 전부 남긴다. 점을 누르면 트레이스 → 예외·로그로 이어 본다.',
  `{${TQ_ERR}}`,
  { color: { mode: 'fixed', fixedColor: '#F2495C' } }, { pointSize: { fixed: 7 } }), 24]]);
// 접힌 행 — 접혀 있으면 쿼리를 안 돌린다. traceId 가 빈 채로 돌면 Tempo 가 500 을 내고 10초 새로고침마다 에러가 쌓인다
collapsedRow('트레이스 상세 — XLog 점·traceID 를 누른 뒤 펼친다 (한 번 펼치면 계속 열려 있음)', 16, [[{
  type: 'traces', title: '트레이스 상세 ($traceId)', datasource: TEMPO,
  description: 'XLog 점이나 트레이스 표의 traceID 를 누르면 여기에 그 트레이스가 열린다. 위쪽 "트레이스 ID" 칸에 직접 넣어도 된다. span 을 펼치면 속성·이벤트(예외)를 볼 수 있다.',
  // trace ID 조회는 queryType 'traceId' — 대시보드 패널(백엔드 실행)에서 'traceql' 로 ID 를 넣으면
  //   "backend TraceQL search queries are not supported" 500 이 난다(Explore 프런트엔드에서만 ID 로 해석)
  // queryType 은 traceql 로 둔다 — 대시보드 패널에서 traceId 타입은 조회 요청 자체를 보내지 않아 빈 화면이 된다.
  //   traceql 칸에 트레이스 ID 만 넣으면 Tempo 데이터소스가 ID 조회로 바꿔 보낸다
  targets: [{ refId: 'A', datasource: TEMPO, queryType: 'traceql', query: '$traceId' }],
  options: {},
}, 24]]);

// ───────────────────────── API ─────────────────────────
row('API — API 이름을 누르면 대시보드 전체가 그 API 로 걸러진다');
line(11, [[{
  type: 'table', title: 'API 별 요청 (선택 구간)', datasource: PROM,
  targets: refs([
    prom(`${rangeInc(HA, "method, uri")} > 0`, '', { format: 'table', instant: true, range: false }),
    prom(`histogram_quantile(0.95, sum by (le, method, uri) (rate(http_server_requests_seconds_bucket{${HA}}[$__range])))`, '', { format: 'table', instant: true, range: false }),
    prom(`histogram_quantile(0.99, sum by (le, method, uri) (rate(http_server_requests_seconds_bucket{${HA}}[$__range])))`, '', { format: 'table', instant: true, range: false }),
    prom(rangeInc(`${HA}, status=~"5.."`, "method, uri"), '', { format: 'table', instant: true, range: false }),
    prom(rangeInc(`${HA}, status=~"4.."`, "method, uri"), '', { format: 'table', instant: true, range: false }),
  ]),
  transformations: [
    { id: 'merge', options: {} },
    { id: 'filterByValue', options: { type: 'exclude', match: 'any', filters: [{ fieldName: 'Value #A', config: { id: 'isNull', options: {} } }] } },
    { id: 'organize', options: {
      excludeByName: { Time: true },
      indexByName: { method: 0, uri: 1, 'Value #A': 2, 'Value #B': 3, 'Value #C': 4, 'Value #D': 5, 'Value #E': 6 },
      renameByName: { method: 'Method', uri: 'API', 'Value #A': '요청수', 'Value #B': 'p95', 'Value #C': 'p99', 'Value #D': '5xx', 'Value #E': '4xx' },
    } },
  ],
  fieldConfig: {
    defaults: { custom: { align: 'auto' } },
    overrides: [
      { matcher: { id: 'byName', options: 'API' }, properties: [{ id: 'links', value: [{ title: '이 API 만 보기', url: '/d/drive-apm-overview/?${__url_time_range}&${env:queryparam}&${instance:queryparam}&${pg:queryparam}&var-uri=${__data.fields.API:percentencode}' }] }] },
      { matcher: { id: 'byName', options: '요청수' }, properties: [{ id: 'decimals', value: 0 }] },
      ...['p95', 'p99'].map((n) => ({ matcher: { id: 'byName', options: n }, properties: [
        { id: 'unit', value: 's' }, { id: 'decimals', value: 3 }, { id: 'custom.cellOptions', value: { type: 'color-text' } },
        { id: 'thresholds', value: { mode: 'absolute', steps: [{ color: 'green', value: null }, { color: 'orange', value: 0.5 }, { color: 'red', value: 1 }] } },
      ] })),
      ...['5xx', '4xx'].map((n) => ({ matcher: { id: 'byName', options: n }, properties: [
        { id: 'decimals', value: 0 }, { id: 'noValue', value: '0' }, { id: 'custom.cellOptions', value: { type: 'color-text' } },
        { id: 'thresholds', value: { mode: 'absolute', steps: [{ color: 'text', value: null }, { color: n === '5xx' ? 'red' : 'orange', value: 1 }] } },
      ] })),
    ],
  },
  options: { showHeader: true, sortBy: [{ displayName: '요청수', desc: true }], footer: { show: false } },
}, 12], [traceTable('최근 요청 (Tempo · 선택한 API: $uri)', `{${TQ}}`, 50), 12]]);

// ───────────────────────── HTTP ─────────────────────────
row('HTTP 요청');
line(8, [
  [ts('상태코드별 요청수', [prom(`sum by (status) (rate(http_server_requests_seconds_count{${H}}[$__rate_interval]))`, '{{status}}')], 'reqps'), 12],
  [ts('응답시간 p50 / p95 / p99 (점 = exemplar → 트레이스)', [
    prom(`histogram_quantile(0.50, sum by (le) (rate(http_server_requests_seconds_bucket{${H}}[$__rate_interval])))`, 'p50', { exemplar: true }),
    prom(`histogram_quantile(0.95, sum by (le) (rate(http_server_requests_seconds_bucket{${H}}[$__rate_interval])))`, 'p95', { exemplar: true }),
    prom(`histogram_quantile(0.99, sum by (le) (rate(http_server_requests_seconds_bucket{${H}}[$__rate_interval])))`, 'p99', { exemplar: true }),
  ], 's'), 12],
]);
line(9, [
  [bar('요청 많은 API Top 10', `topk(10, ${rangeInc(HA, "method, uri")})`, '{{method}} {{uri}}', 'short'), 8],
  [bar('느린 API Top 10 (p95)', `topk(10, histogram_quantile(0.95, sum by (le, method, uri) (rate(http_server_requests_seconds_bucket{${HA}}[$__range]))))`, '{{method}} {{uri}}', 's'), 8],
  [bar('5xx 많은 API Top 10', `topk(10, ${rangeInc(`${HA}, status=~"5.."`, "method, uri, status")} > 0)`, '{{status}} {{method}} {{uri}}', 'short'), 8],
]);

// ───────────────────────── 동시성·병목 ─────────────────────────
row('동시성 · 병목 (요청이 어디서 기다리나)');
line(8, [
  [ts('Tomcat 스레드 · 처리 중 요청', [
    prom(`sum by (instance) (tomcat_threads_busy_threads{${S}})`, '바쁜 스레드 {{instance}}'),
    prom(`sum by (instance) (tomcat_threads_current_threads{${S}})`, '만들어진 스레드 {{instance}}'),
    prom(`sum by (instance) (tomcat_threads_config_max_threads{${S}})`, '최대 {{instance}}'),
    prom(`sum by (instance) (http_server_requests_active_seconds_gcount{${S}})`, '처리 중 요청 {{instance}}'),
  ], 'short', { description: '바쁜 스레드가 최대에 붙으면 요청이 Tomcat 대기열에서 기다린다' }), 8],
  [ts('DB 커넥션 풀 (Hikari)', [
    prom(`sum by (instance) (hikaricp_connections_active{${S}})`, '사용 중 {{instance}}'),
    prom(`sum by (instance) (hikaricp_connections_idle{${S}})`, '유휴 {{instance}}'),
    prom(`sum by (instance) (hikaricp_connections_pending{${S}})`, '대기 {{instance}}'),
    prom(`sum by (instance) (hikaricp_connections_max{${S}})`, '최대 {{instance}}'),
  ], 'short', { description: '사용 중이 최대에 붙고 대기가 생기면 DB 커넥션이 병목' }), 8],
  [ts('커넥션 얻는 시간 · 쓰는 시간 (평균) · 타임아웃', [
    prom(`sum(rate(hikaricp_connections_acquire_seconds_sum{${S}}[$__rate_interval])) / clamp_min(sum(rate(hikaricp_connections_acquire_seconds_count{${S}}[$__rate_interval])), 1e-9)`, '얻는 시간'),
    prom(`sum(rate(hikaricp_connections_usage_seconds_sum{${S}}[$__rate_interval])) / clamp_min(sum(rate(hikaricp_connections_usage_seconds_count{${S}}[$__rate_interval])), 1e-9)`, '쓰는 시간(빌려서 반납까지)'),
    prom(`sum(rate(hikaricp_connections_timeout_total{${S}}[$__rate_interval]))`, '타임아웃/초'),
  ], 's', { overrides: [{ matcher: { id: 'byName', options: '타임아웃/초' }, properties: [{ id: 'unit', value: 'ops' }, { id: 'custom.axisPlacement', value: 'right' }, { id: 'color', value: { mode: 'fixed', fixedColor: 'red' } }] }] }), 8],
]);
line(8, [
  [ts('S3 커넥션 — 빌리는 시간 p95 · 대기 초과(503)/초', [
    prom(`histogram_quantile(0.95, sum by (le, instance) (rate(drive_s3_http_acquire_seconds_bucket{${S}}[$__rate_interval])))`, 'p95 {{instance}}'),
    prom(`sum by (instance) (rate(drive_s3_http_acquire_timeout_total{${S}}[$__rate_interval]))`, '대기 초과/초 {{instance}}'),
  ], 's', { overrides: [{ matcher: { id: 'byRegexp', options: '대기 초과.*' }, properties: [{ id: 'unit', value: 'ops' }, { id: 'custom.axisPlacement', value: 'right' }] }] }), 8],
  [ts('다운로드 스트림 — 동시 다운로드 · 상한 · 거절/초', [
    prom(`sum by (instance) (executor_active_threads{${S}, name="driveStreamExecutor"})`, '동시 다운로드 {{instance}}'),
    prom(`sum by (instance) (executor_pool_max_threads{${S}, name="driveStreamExecutor"})`, '상한 {{instance}}'),
    prom(`sum by (instance) (rate(drive_download_stream_rejected_total{${S}}[$__rate_interval]))`, '거절/초 {{instance}}'),
  ], 'short'), 8],
  [ts('네트워크 처리량 (Tomcat 수신 · 송신) · 연결 수', [
    prom(`sum by (instance) (rate(tomcat_global_received_bytes_total{${S}}[$__rate_interval]))`, '수신 {{instance}}'),
    prom(`sum by (instance) (rate(tomcat_global_sent_bytes_total{${S}}[$__rate_interval]))`, '송신 {{instance}}'),
    prom(`sum by (instance) (tomcat_connections_current_connections{${S}})`, '연결 수 {{instance}}'),
  ], 'Bps', { overrides: [{ matcher: { id: 'byRegexp', options: '연결 수.*' }, properties: [{ id: 'unit', value: 'short' }, { id: 'custom.axisPlacement', value: 'right' }] }] }), 8],
]);

// ───────────────────────── JVM ─────────────────────────
row('JVM');
line(8, [
  [ts('CPU (앱 프로세스 / 할당 코어 · 시스템)', [
    prom(`sum by (instance) (rate(process_cpu_time_ns_total{${S}}[$__rate_interval])) / 1e9 / sum by (instance) (system_cpu_count{${S}})`, '앱 {{instance}}'),
    prom(`avg by (instance) (system_cpu_usage{${S}})`, '시스템 전체 {{instance}}'),
  ], 'percentunit', { min: 0 }), 8],
  [ts('힙 (사용 · 커밋 · 최대)', [
    prom(`sum by (instance) (jvm_memory_used_bytes{${S}, area="heap"})`, '사용 {{instance}}'),
    prom(`sum by (instance) (jvm_memory_committed_bytes{${S}, area="heap"})`, '커밋 {{instance}}'),
    prom(`sum by (instance) (jvm_memory_max_bytes{${S}, area="heap"})`, '최대 {{instance}}'),
  ], 'bytes'), 8],
  [ts('Non-Heap (영역별)', [prom(`sum by (id) (jvm_memory_used_bytes{${S}, area="nonheap"})`, '{{id}}')], 'bytes', { stack: true }), 8],
]);
line(8, [
  [ts('GC 멈춤 시간 (초당) · 횟수', [
    prom(`sum by (gc, cause) (rate(jvm_gc_pause_seconds_sum{${S}}[$__rate_interval]))`, '{{gc}} · {{cause}}'),
  ], 's', { description: '1초 중 GC 로 멈춘 시간. 0.05(5%) 를 넘으면 힙이 부족하거나 할당이 너무 많다' }), 8],
  [ts('GC 후 Old 영역 · 메모리 할당 속도', [
    prom(`max by (instance) (jvm_memory_usage_after_gc{${S}, area="heap", pool="long-lived"})`, 'GC 후 Old 비율 {{instance}}'),
    prom(`sum by (instance) (rate(jvm_gc_memory_allocated_bytes_total{${S}}[$__rate_interval]))`, '할당/초 {{instance}}'),
  ], 'percentunit', { overrides: [{ matcher: { id: 'byRegexp', options: '할당.*' }, properties: [{ id: 'unit', value: 'Bps' }, { id: 'custom.axisPlacement', value: 'right' }] }] }), 8],
  [ts('스레드 (상태별)', [prom(`sum by (state) (jvm_threads_states_threads{${S}})`, '{{state}}')], 'short', { stack: true }), 8],
]);

// ───────────────────────── 프로파일 ─────────────────────────
// Pyroscope Java 에이전트(JFR) — Windows 라 async-profiler 가 없어 지금은 CPU 프로파일만 들어온다
const PYRO = { type: 'grafana-pyroscope-datasource', uid: 'pyroscope' };
const CPU_PROFILE = 'process_cpu:cpu:nanoseconds:cpu:nanoseconds';
const PYRO_SEL = '{service_name="drive-api", env=~"${env:regex}"}';
row('프로파일 (Pyroscope) — 선택 구간에서 CPU 를 쓴 메서드');
line(14, [
  [{
    type: 'timeseries', title: 'CPU 프로파일 샘플 (초당 CPU 시간)', datasource: PYRO,
    description: '에이전트가 15초마다 올린 CPU 샘플 합계. 튄 구간을 드래그해 좁히면 오른쪽 불꽃 그래프가 그 구간만 보여 준다.',
    targets: [{ refId: 'A', datasource: PYRO, queryType: 'metrics', profileTypeId: CPU_PROFILE, labelSelector: PYRO_SEL, groupBy: ['env'] }],
    fieldConfig: { defaults: { unit: 'ns', custom: { lineWidth: 1, fillOpacity: 20, showPoints: 'never', drawStyle: 'line' } }, overrides: [] },
    options: { legend: { displayMode: 'list', placement: 'bottom' }, tooltip: { mode: 'multi', sort: 'desc' } },
  }, 8],
  [{
    type: 'flamegraph', title: 'CPU 불꽃 그래프 (drive-api)', datasource: PYRO,
    description: '넓을수록 그 메서드(와 그 아래 호출)가 CPU 를 많이 썼다. 칸을 누르면 그 아래만 확대, 위쪽 검색으로 com.thinkfree 같은 패키지를 강조할 수 있다.',
    targets: [{ refId: 'A', datasource: PYRO, queryType: 'profile', profileTypeId: CPU_PROFILE, labelSelector: PYRO_SEL, groupBy: [] }],
    options: {},
  }, 16],
]);

// ───────────────────────── PostgreSQL ─────────────────────────
row('PostgreSQL ($pg)');
line(8, [
  [ts('세션 (상태별)', [prom(`sum by (state) (pg_stat_activity_count{${PG}})`, '{{state}}')], 'short', { stack: true }), 6],
  [ts('트랜잭션 (초당)', [
    prom(`sum(rate(pg_stat_database_xact_commit{${PG}}[$__rate_interval]))`, 'commit'),
    prom(`sum(rate(pg_stat_database_xact_rollback{${PG}}[$__rate_interval]))`, 'rollback'),
  ], 'ops'), 6],
  [ts('캐시 적중률', [prom(`sum(rate(pg_stat_database_blks_hit{${PG}}[$__rate_interval])) / clamp_min(sum(rate(pg_stat_database_blks_hit{${PG}}[$__rate_interval])) + sum(rate(pg_stat_database_blks_read{${PG}}[$__rate_interval])), 1e-9)`, '적중률')], 'percentunit'), 6],
  [ts('잠금 대기 (세션 수 · 최장 대기)', [
    prom(`sum(drive_pg_lock_wait_sessions{${PG}})`, '대기 세션'),
    prom(`max(drive_pg_lock_wait_max_seconds{${PG}})`, '최장 대기'),
  ], 'short', { overrides: [{ matcher: { id: 'byName', options: '최장 대기' }, properties: [{ id: 'unit', value: 's' }, { id: 'custom.axisPlacement', value: 'right' }] }] }), 6],
]);

// ───────────────────────── 로그 ─────────────────────────
row('로그');
line(7, [[ts('로그 레벨별 건수 (초당)', [prom(`sum by (level) (rate(log4j2_events_total{${S}, level=~"warn|error|fatal|info"}[$__rate_interval]))`, '{{level}}')], 'ops', { bars: true, stack: true, fill: 80 }), 24]]);
line(12, [
  [logs('WARN · ERROR 로그 (trace_id 를 누르면 트레이스)', '{service_name="drive-api", env=~"$env", level=~"WARN|ERROR"} |= "$search"'), 12],
  [logs('전체 로그 (위쪽 "로그 검색" 칸으로 거르기)', '{service_name="drive-api", env=~"$env"} |= "$search"'), 12],
]);

// ───────────────────────── 트레이스 ─────────────────────────
row('트레이스');
line(10, [
  [traceTable('최근 에러 트레이스', `{${TQ_ERR}}`), 12],
  [traceTable('느린 요청 트레이스 (1초 이상)', `{${TQ} && duration>1s}`), 12],
]);

const dashboard = {
  title: 'Drive APM 개요',
  uid: 'drive-apm-overview',
  description: 'Spring Actuator(Micrometer) 지표 + Loki 로그 + Tempo 트레이스. XLog·히트맵에서 요청 하나를 눌러 트레이스·로그로 이어 본다.',
  tags: ['drive', 'apm'],
  timezone: 'browser',
  schemaVersion: 41,
  version: 1,
  editable: true,
  graphTooltip: 1,
  time: { from: 'now-30m', to: 'now' },
  refresh: '10s',
  templating: {
    list: [
      { name: 'env', label: '환경', type: 'query', datasource: PROM, query: { qryType: 1, query: 'label_values(up{job="drive-api"}, env)', refId: 'PrometheusVariableQueryEditor-VariableQuery' }, definition: 'label_values(up{job="drive-api"}, env)', refresh: 2, includeAll: true, multi: true, allValue: '.*', current: { text: 'All', value: '$__all' }, sort: 1, options: [] },
      { name: 'instance', label: '인스턴스', type: 'query', datasource: PROM, query: { qryType: 1, query: 'label_values(up{job="drive-api", env=~"$env"}, instance)', refId: 'PrometheusVariableQueryEditor-VariableQuery' }, definition: 'label_values(up{job="drive-api", env=~"$env"}, instance)', refresh: 2, includeAll: true, multi: true, allValue: '.*', current: { text: 'All', value: '$__all' }, sort: 1, options: [] },
      { name: 'uri', label: 'API', type: 'query', datasource: PROM, query: { qryType: 1, query: 'label_values(http_server_requests_seconds_count{job="drive-api", env=~"$env", uri!~"/actuator.*"}, uri)', refId: 'PrometheusVariableQueryEditor-VariableQuery' }, definition: 'label_values(http_server_requests_seconds_count{job="drive-api", env=~"$env", uri!~"/actuator.*"}, uri)', refresh: 2, includeAll: true, multi: false, allValue: '.*', current: { text: 'All', value: '$__all' }, sort: 1, options: [] },
      { name: 'pg', label: 'DB', type: 'query', datasource: PROM, query: { qryType: 1, query: 'label_values(pg_stat_database_xact_commit{job=~"postgres|postgres-loadtest"}, server)', refId: 'PrometheusVariableQueryEditor-VariableQuery' }, definition: 'label_values(pg_stat_database_xact_commit{job=~"postgres|postgres-loadtest"}, server)', refresh: 2, includeAll: true, multi: true, allValue: '.*', current: { text: 'All', value: '$__all' }, sort: 1, options: [] },
      { name: 'search', label: '로그 검색', type: 'textbox', query: '', current: { text: '', value: '' }, options: [] },
      { name: 'traceId', label: '트레이스 ID', type: 'textbox', query: '', current: { text: '', value: '' }, options: [] },
    ],
  },
  annotations: { list: [{ builtIn: 1, datasource: { type: 'grafana', uid: '-- Grafana --' }, enable: true, hide: true, iconColor: 'rgba(0, 211, 255, 1)', name: 'Annotations & Alerts', type: 'dashboard' }] },
  links: [],
  panels,
};

writeFileSync(process.argv[2], JSON.stringify(dashboard, null, 2) + '\n');
console.log(`panels=${panels.length}`);
