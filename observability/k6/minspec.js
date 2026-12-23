// Stowbase 일반 사용 시나리오 — 1 iteration = 동작 1개(요청 1건, 업로드 폴더 준비 등 첫 회 제외)
// 최소사양 측정(run-minspec.ps1·run-sweep.ps1)용. 데이터는 minspec-seed.sql(perf 테넌트·perf0001~1000@perf.test)
// (gerrit stowbase/perf-test/k6/stowbase.js 에서 가져와 BASE 기본값만 이 저장소의 loadtest 앱으로 바꿨다)
//
// MODE=rate  : 고정 도착률(think time 없음). RATE=초당 요청 수, DURATION. → 사양별 최대 TPS
// MODE=users : 고정 가상 사용자 VUS 명, 동작 사이 THINK_MIN~THINK_MAX 초 대기. → 최대 동시 사용자
//
// 판정 기준(SLO): 가벼운 조회 p95<1s, 검색·트리 p95<2s, 전체 p99<3s, 에러율(5xx·타임아웃·네트워크) <1%
import http from 'k6/http';
import { check, sleep } from 'k6';
import { Rate, Counter } from 'k6/metrics';

const BASE = __ENV.BASE || 'http://localhost:8082/t/perf';
const MODE = __ENV.MODE || 'rate';
const USER_COUNT = 1000;
const PASSWORD = 'PerfUser!2345';
const THINK_MIN = Number(__ENV.THINK_MIN || 3);
const THINK_MAX = Number(__ENV.THINK_MAX || 10);
const LABEL = __ENV.LABEL || 'run';

const serverErrors = new Rate('server_errors');      // 5xx·타임아웃·네트워크 오류만
const clientErrors = new Counter('client_errors');   // 4xx (시나리오 문제 확인용, SLO 미포함)
// 서버까지 못 간 연결 실패(Docker Desktop 네트워크 경로의 dial timeout = k6 error_code 1211) — 서버 SLO 와 분리해 따로 센다
const netErrors = new Counter('net_errors');

const scenarios = MODE === 'rate'
  ? {
      main: {
        executor: 'constant-arrival-rate',
        rate: Number(__ENV.RATE || 50), timeUnit: '1s',
        duration: __ENV.DURATION || '3m',
        preAllocatedVUs: Number(__ENV.PRE_VUS || 200), maxVUs: Number(__ENV.MAX_VUS || 1000),
      },
    }
  : {
      main: {
        executor: 'ramping-vus',
        startVUs: 0,
        stages: [
          { duration: __ENV.RAMP || '1m', target: Number(__ENV.VUS || 100) },
          { duration: __ENV.DURATION || '4m', target: Number(__ENV.VUS || 100) },
        ],
        gracefulRampDown: '10s',
      },
    };

export const options = {
  scenarios,
  setupTimeout: '10m',
  // url 태그(리소스 번호 포함)는 시계열 폭증 — 이름(name=action)으로만 묶는다
  systemTags: ['status', 'method', 'name', 'scenario', 'expected_response', 'error_code'],
  discardResponseBodies: false,
  summaryTrendStats: ['avg', 'med', 'p(90)', 'p(95)', 'p(99)', 'max'],
  thresholds: {
    'http_req_duration{kind:light}': ['p(95)<1000'],
    'http_req_duration{kind:heavy}': ['p(95)<2000'],
    'http_req_duration{measured:y}': ['p(99)<3000'],
    server_errors: ['rate<0.01'],
    // rate 모드: 목표 도착률을 못 따라가 버린 요청(dropped)이 있으면 그 TPS 를 처리했다고 볼 수 없다
    ...(MODE === 'rate' ? { dropped_iterations: ['count==0'] } : {}),
    // 태그별 통계를 요약에 남기려고 선언만(판정 아님)
    'http_req_duration{action:list}': ['max>=0'],
    'http_req_duration{action:detail}': ['max>=0'],
    'http_req_duration{action:recent}': ['max>=0'],
    'http_req_duration{action:starred}': ['max>=0'],
    'http_req_duration{action:shared}': ['max>=0'],
    'http_req_duration{action:search}': ['max>=0'],
    'http_req_duration{action:tree}': ['max>=0'],
    'http_req_duration{action:upload}': ['max>=0'],
    'http_req_duration{action:download}': ['max>=0'],
    'http_req_duration{action:rename}': ['max>=0'],
    'http_req_duration{action:delete}': ['max>=0'],
    'http_req_duration{action:login}': ['max>=0'],
  },
};

// 동작 비율(합 100)
const MIX = [
  ['list', 35], ['detail', 10], ['recent', 10], ['starred', 5], ['shared', 5],
  ['search', 10], ['tree', 5], ['upload', 8], ['download', 7], ['rename', 3], ['delete', 2],
];
const CUM = []; { let s = 0; for (const [a, w] of MIX) { s += w; CUM.push([a, s]); } }
const pickAction = () => { const r = Math.random() * 100; return CUM.find(([, s]) => r < s)[0]; };
const KEYWORDS = ['보고서', '회의록', 'report', 'design', 'budget', '2026', 'minutes', '견적'];
const UPLOAD_BODY = 'x'.repeat(100 * 1024); // 100KB 텍스트

// k6 는 iteration 마다 VU 쿠키 저장소를 비우므로 setup() 에서 받은 access token 을 Cookie 헤더로 직접 붙인다
let H = null, J = null;

// VU별 상태
const st = { user: 0, loggedIn: false, stale: false, folders: [], rootFiles: [], uploadFolder: null, uploaded: [] };
const actionCount = new Counter('actions');

// 측정 전에 1,000명 전원 로그인 + 폴더·루트 파일 목록 수집(측정 지표에서 제외: kind=setup)
export function setup() {
  const users = [];
  const login = (i) => ['POST', `${BASE}/api/v1/auth/login`,
    JSON.stringify({ userId: `perf${String(i).padStart(4, '0')}@perf.test`, encPwd: PASSWORD }),
    { headers: { 'Content-Type': 'application/json' }, tags: { action: 'login', kind: 'setup', measured: 'n' } }];
  for (let s = 1; s <= USER_COUNT; s += 25) {
    const ids = []; for (let i = s; i < s + 25 && i <= USER_COUNT; i++) ids.push(i);
    const res = http.batch(ids.map(login));
    ids.forEach((i, k) => {
      const c = res[k].cookies && res[k].cookies.STOWBASE_AT_USER;
      users[i] = { cookie: c ? `STOWBASE_AT_USER=${c[0].value}` : null };
    });
  }
  for (let s = 1; s <= USER_COUNT; s += 25) {
    const ids = []; for (let i = s; i < s + 25 && i <= USER_COUNT; i++) if (users[i].cookie) ids.push(i);
    const hdr = (i) => ({ headers: { 'X-Stowbase-Role': 'USER', Cookie: users[i].cookie }, tags: { kind: 'setup', measured: 'n', action: 'setup' } });
    const trees = http.batch(ids.map((i) => ['GET', `${BASE}/api/v1/resources/tree`, null, hdr(i)]));
    const roots = http.batch(ids.map((i) => ['GET', `${BASE}/api/v1/resources?st=MY&ps=50&rt=FILE`, null, hdr(i)]));
    ids.forEach((i, k) => {
      const tree = dataOf(trees[k]) || [];
      users[i].folders = tree.filter((f) => f.resourceName !== '대용량폴더' && !f.resourceName.startsWith('k6_')).map((f) => f.resourceSeq);
      users[i].bulk = (tree.find((f) => f.resourceName === '대용량폴더') || {}).resourceSeq || null;
      users[i].rootFiles = (dataOf(roots[k]) || []).filter((r) => r.sizeByte === 51200).map((r) => r.resourceSeq);
    });
  }
  const ok = users.filter((u) => u && u.cookie && u.rootFiles.length).length;
  console.log(`setup: ${ok}/${USER_COUNT} users ready`);
  return { users };
}

function tagged(action, kind, extra = {}) {
  return { tags: { name: action, action, kind, measured: kind === 'setup' ? 'n' : 'y', ...extra } };
}
function record(res, action) {
  const s = res.status;
  const dialFail = s === 0 && res.error_code === 1211;
  if (dialFail) netErrors.add(1, { action });
  serverErrors.add(!dialFail && (s === 0 || s >= 500));
  if (s >= 400 && s < 500) { clientErrors.add(1, { action, status: String(s) }); }
  return s;
}
function req(method, path, body, params, action, kind) {
  const p = Object.assign({}, params, tagged(action, kind));
  const res = http.request(method, `${BASE}${path}`, body, p);
  record(res, action);
  // 토큰 만료(기본 jwt.accessExp 1h 보다 긴 실행) — 다음 iteration 에서 setup 쿠키가 아니라 새로 로그인한다
  if (res.status === 401) { st.loggedIn = false; st.stale = true; }
  return res;
}
const dataOf = (res) => { try { return res.json('data'); } catch (e) { return null; } };
const rand = (arr) => arr[Math.floor(Math.random() * arr.length)];

// 측정 지표에서 제외(kind=setup)하고 server_errors 에도 넣지 않는다
function relogin(i) {
  const res = http.post(`${BASE}/api/v1/auth/login`,
    JSON.stringify({ userId: `perf${String(i).padStart(4, '0')}@perf.test`, encPwd: PASSWORD }),
    { headers: { 'Content-Type': 'application/json' }, tags: { name: 'login', action: 'login', kind: 'setup', measured: 'n' } });
  const c = res.cookies && res.cookies.STOWBASE_AT_USER;
  return c && c.length ? `STOWBASE_AT_USER=${c[0].value}` : null;
}

function ensureSession(data) {
  if (st.loggedIn) return;
  st.user = ((__VU - 1) % USER_COUNT) + 1;
  const u = data.users[st.user];
  if (!u || !u.cookie) return;
  const cookie = st.stale ? relogin(st.user) : u.cookie;
  if (!cookie) return;   // 재로그인 실패면 다음 iteration 에서 다시 시도
  st.stale = false;
  H = { headers: { 'X-Stowbase-Role': 'USER', Cookie: cookie } };
  J = { headers: { 'X-Stowbase-Role': 'USER', 'Content-Type': 'application/json', Cookie: cookie } };
  st.folders = u.folders; st.bulkFolder = u.bulk; st.rootFiles = u.rootFiles;
  st.loggedIn = true;
}

function ensureUploadFolder() {
  if (st.uploadFolder) return st.uploadFolder;
  const name = `k6_${LABEL}_${__VU}_${Date.now()}`;
  const d = dataOf(req('POST', '/api/v1/folders', JSON.stringify({ fn: name }), J, 'mkdir', 'setup'));
  st.uploadFolder = d && d.resourceSeq;
  return st.uploadFolder;
}

const actions = {
  list() {
    // 일반 폴더 90%, 루트 9%, 헤비 유저의 대용량 폴더 1%
    const r = Math.random();
    const pfs = r < 0.01 && st.bulkFolder ? `&pfs=${st.bulkFolder}` : r < 0.10 ? '' : `&pfs=${rand(st.folders)}`;
    req('GET', `/api/v1/resources?st=MY&ps=50${pfs}`, null, H, 'list', 'light');
  },
  detail() { req('GET', `/api/v1/resources/${rand(st.rootFiles)}`, null, H, 'detail', 'light'); },
  recent() { req('GET', '/api/v1/recent?ps=20', null, H, 'recent', 'light'); },
  starred() { req('GET', '/api/v1/starred?ps=20', null, H, 'starred', 'light'); },
  shared() { req('GET', '/api/v1/shared?ps=20', null, H, 'shared', 'light'); },
  search() { req('GET', `/api/v1/resources?st=ALL&ps=50&sk=${encodeURIComponent(rand(KEYWORDS))}`, null, H, 'search', 'heavy'); },
  tree() { req('GET', '/api/v1/resources/tree', null, H, 'tree', 'heavy'); },
  upload() {
    const pfs = ensureUploadFolder();
    const body = { pfs: String(pfs), file: http.file(UPLOAD_BODY, `up_${__VU}_${__ITER}_${Date.now()}.txt`, 'text/plain') };
    const d = dataOf(req('POST', '/api/v1/files', body, H, 'upload', 'write'));
    if (d && d.resourceSeq) st.uploaded.push(d.resourceSeq);
  },
  download() { req('GET', `/api/v1/files/${rand(st.rootFiles)}/download`, null, Object.assign({ responseType: 'none' }, H), 'download', 'light'); },
  rename() {
    if (st.uploaded.length === 0) return actions.upload();
    const seq = rand(st.uploaded);
    req('PATCH', `/api/v1/files/${seq}/rename`, JSON.stringify({ rn: `rn_${__VU}_${__ITER}_${Date.now()}.txt` }), J, 'rename', 'write');
  },
  delete() {
    if (st.uploaded.length === 0) return actions.upload();
    const seq = st.uploaded.shift();
    req('PATCH', `/api/v1/files/${seq}/delete`, null, H, 'delete', 'write');
  },
};

export default function (data) {
  ensureSession(data);
  if (!st.loggedIn) { sleep(1); return; }
  actions[pickAction()]();
  actionCount.add(1);
  if (MODE === 'users') sleep(THINK_MIN + Math.random() * (THINK_MAX - THINK_MIN));
}

export function handleSummary(data) {
  const out = __ENV.OUT || `/results/${LABEL}.json`;
  const m = data.metrics;
  const v = (k, f) => (m[k] && m[k].values[f] !== undefined ? m[k].values[f] : NaN);
  const ms = (x) => (isNaN(x) ? '-' : `${Math.round(x)}ms`);
  // k6 시간 형식(1m30s, 1h, 90s, 500ms …)을 초로. 해석 못 하면 NaN
  const secs = (s) => {
    const unit = { h: 3600, m: 60, s: 1, ms: 0.001 };
    if (!/^(\d+(\.\d+)?(h|ms|m|s))+$/.test(s || '')) return NaN;
    let t = 0;
    for (const [, n, , u] of s.matchAll(/(\d+(\.\d+)?)(h|ms|m|s)/g)) t += Number(n) * unit[u];
    return t;
  };
  // users 모드의 actions 는 램프업 구간까지 포함하므로 전체 실행 시간(램프업+유지)으로 나눈 평균이다
  const window = MODE === 'rate' ? secs(__ENV.DURATION || '3m') : secs(__ENV.RAMP || '1m') + secs(__ENV.DURATION || '4m');
  const windowLabel = MODE === 'rate' ? `steady window ${window}s` : `whole run incl. ramp ${window}s`;
  const lines = [`== ${LABEL}  actions=${v('actions', 'count')}  tps=${(v('actions', 'count') / window).toFixed(1)} (${windowLabel})  ` +
    `server_err=${(v('server_errors', 'rate') * 100).toFixed(2)}%  client_err=${v('client_errors', 'count') || 0}  net_err=${v('net_errors', 'count') || 0}  ` +
    `vus_max=${v('vus_max', 'value')}  dropped=${v('dropped_iterations', 'count') || 0}`];
  for (const k of Object.keys(m).filter((k) => k.startsWith('http_req_duration{')).sort()) {
    lines.push(`  ${k.padEnd(42)} p50=${ms(v(k, 'med'))} p95=${ms(v(k, 'p(95)'))} p99=${ms(v(k, 'p(99)'))} max=${ms(v(k, 'max'))}`);
  }
  const failed = Object.entries(m).filter(([, x]) => x.thresholds && Object.values(x.thresholds).some((t) => !t.ok)).map(([k]) => k)
    .filter((k) => !k.includes('action:'));
  lines.push(`  SLO: ${failed.length ? 'FAIL ' + failed.join(', ') : 'PASS'}`);
  return { [out]: JSON.stringify(data, null, 1), stdout: lines.join('\n') + '\n' };
}
