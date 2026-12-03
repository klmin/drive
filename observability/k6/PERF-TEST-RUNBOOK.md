# 성능 테스트 런북 — 최소사양 측정 1회 돌리고 그 구간 남기기

부하 테스트 DB·스토리지에 앱을 붙여 k6 를 돌리는 방법과, 측정한 구간을 나중에 다시 볼 수 있게 남기는 방법을 정리한다.
남기는 방법은 세 가지이고, 오래 남는 순서로 고정 링크(14일) < Grafana 스냅샷(지울 때까지) < 결과 폴더(git)다.
각 구성 요소가 어떻게 동작하는지는 `../README.md` 와 `README.md`(이 폴더)를 본다.

## 1. 준비

### 1-1. 관측 스택과 부하 테스트 DB·스토리지

```powershell
cd C:\intelliJProject\klmin-drive\observability
docker compose --profile loadtest up -d
docker compose ps
```

- 환경 이름(`env`)은 **두 곳에 같은 값**을 넣는다. 한쪽만 바꾸면 대시보드 `env` 필터에서 지표와 트레이스가 서로 다른 값으로 갈라진다.

  | 어디 | 무엇에 붙나 | 값 넣는 곳 |
  |---|---|---|
  | `observability/.env` 의 `DRIVE_ENV` | 지표·로그(Alloy 가 수집하면서 붙임) | 바꾼 뒤 Alloy 만 다시 띄운다: `docker compose up -d --no-deps alloy` |
  | 앱의 `DRIVE_ENV` | 트레이스(`deployment.environment`, 앱이 직접 Tempo 로 보냄) | "DriveAPI (loadtest)" 실행 구성의 `--DRIVE_ENV=perf_1`(기본) — 바꾸면 앱을 다시 띄운다 |

  - 기본은 둘 다 `perf_1` 이다(`.env` 는 손으로 맞춘다). 회차를 나눠 보려면 두 곳을 같이 바꾼다(예: `perf_2`). 1-3 의 Pyroscope `pyroscope.labels` env 도 같은 값으로.
  - 이전 셸에 `DRIVE_ENV` 가 남아 있으면 `.env` 보다 우선한다. compose 는 **새 터미널에서** 실행한다.
- 부하 테스트 DB 는 `localhost:15440`(DB·계정 `drive_load`), 스토리지는 RustFS `localhost:19010`(버킷 `drive-load`)이다.

### 1-2. 데이터

이미 들어 있으면 건너뛴다(사용자 1,000명, 파일 26만·폴더 6.5만, 루트 파일 15,000개는 실제 객체 50KB).
처음부터 넣을 때는 빈 DB 를 만들고, 앱을 한 번 띄워 Flyway 스키마를 만든 뒤 나머지를 넣는다.

```powershell
cd C:\intelliJProject\klmin-drive\observability
docker compose exec -T loadtest-db psql -U drive_load -d postgres -c "DROP DATABASE drive_load" -c "CREATE DATABASE drive_load"
docker compose exec -T loadtest-db psql -U drive_load -d drive_load -c "CREATE EXTENSION IF NOT EXISTS pgcrypto; CREATE EXTENSION IF NOT EXISTS pg_stat_statements;"
```
여기서 앱(1-3)을 한 번 띄웠다가 내린다. 그다음:
```powershell
docker compose exec -T loadtest-db psql -U drive_load -d drive_load -c "UPDATE tb_tenant SET subdomain='perf' WHERE tenant_seq=1" -c "UPDATE tb_user SET enc_pwd='{bcrypt}'||crypt('PerfAdmin!2345', gen_salt('bf',10)) WHERE user_seq=2"
cmd /c "docker compose exec -T loadtest-db psql -U drive_load -d drive_load -v ON_ERROR_STOP=1 -v phase=users < k6\minspec-seed.sql"
cmd /c "docker compose exec -T loadtest-db psql -U drive_load -d drive_load -v ON_ERROR_STOP=1 < k6\minspec-resources.sql"
cmd /c "docker compose exec -T loadtest-db psql -U drive_load -d drive_load -v ON_ERROR_STOP=1 -v phase=social < k6\minspec-seed.sql"
```
(SQL 파일은 `cmd /c ... <` 로 넘긴다. PowerShell 5.1 의 `Get-Content | docker` 파이프는 한글을 `?` 로 바꿔 '대용량폴더' 같은 이름이 깨진다)

- 계정: 관리자 `admin` / `PerfAdmin!2345`, 사용자 `perf0001@perf.test` ~ `perf1000@perf.test` / `PerfUser!2345`(부하 테스트 DB 전용 값)
- 다운로드 대상 루트 파일은 스토리지에 객체가 있어야 한다. 키 목록은 `SELECT resource_save_name FROM tb_resource WHERE resource_type='FILE' AND parent_folder_seq IS NULL`,
  올리기는 `amazon/aws-cli` 컨테이너(네트워크 `drive-observability_default`, 엔드포인트 `http://loadtest-storage:9000`)로 한다.

### 1-3. 앱

IntelliJ 실행 구성 **"DriveAPI (loadtest)"** 로 띄운다(서비스 8082, 관리 8091). 평소 DriveAPI(8080)는 관리 포트 8091 이 겹쳐서 끈다.

- 실행 구성에 들어 있는 것: 부하 테스트 DB·스토리지 주소, 로그인 제한 끄기(`--DRIVE_RATE_LIMIT_ENABLED=false` — 기본값은 IP 당 분당 100회라
  k6 가 한 IP 로 1,000명을 로그인시키면 막힌다), 트레이스 100% 내보내기, 트레이스 환경 이름(`--DRIVE_ENV=perf_1`, 1-1)
- **Pyroscope 프로파일(선택)** — 에이전트 jar 위치가 PC 마다 달라 저장소 실행 구성에는 넣지 않았다. "Drive APM 개요" 의 프로파일 행을 보려면:
  1. 공식 릴리스(github.com/grafana/pyroscope-java, v2.9.2 에서 확인)의 `pyroscope.jar` 를 저장소 밖(예: `C:\tools\pyroscope\`)에 받는다.
  2. 실행 구성의 VM 옵션 뒤에 덧붙인다(로컬에서만 바꾸고 커밋하지 않는다).
     ```
     -javaagent:C:/tools/pyroscope/pyroscope.jar -Dpyroscope.application.name=drive-api -Dpyroscope.server.address=http://localhost:4040 -Dpyroscope.profiler.type=JFR -Dpyroscope.profiler.event=cpu -Dpyroscope.profiler.alloc=512k -Dpyroscope.profiler.lock=10ms -Dpyroscope.upload.interval=15s -Dpyroscope.labels=env=perf_1
     ```
     Windows 는 async-profiler 가 없어 JFR 방식이고 `profiler.event=itimer` 는 못 쓴다. 지금은 CPU 프로파일만 들어온다. `pyroscope.labels` 의 env 는 1-1 의 `DRIVE_ENV` 와 맞춘다.
  3. 띄운 뒤 http://localhost:4040 또는 대시보드 프로파일 행에 `drive-api` 가 보이면 된다. 에이전트 없이 띄우면 그 행만 빈다.
- IntelliJ 없이 띄울 때는 jar 로 같은 인자를 준다.
  ```powershell
  cd C:\intelliJProject\klmin-drive\DriveAPI
  mvn -q -Dfrontend.skip=true -DskipTests package
  ```
  (`mvn` 이 PATH 에 없으면 IntelliJ 내장 Maven 이나 `~/.m2/wrapper/dists/apache-maven-*/.../bin/mvn` 을 쓴다. `DriveAPI/mvnw` 는 `.mvn/wrapper` 가 없어 지금 동작하지 않는다)
  그다음 `java <실행 구성의 VM 옵션> -jar target\Thinkfree-Drive-*.jar <실행 구성의 프로그램 인자>` (`.run/DriveAPI (loadtest).run.xml` 에서 복사)
- IntelliJ·jar 로 띄운 앱은 CPU 제한이 없다. TPS 숫자는 사양 비교용이 아니라 흐름·회귀 확인용이다(vCPU·힙을 묶은 사양 측정은 5장 `run-sweep.ps1`).

확인: http://localhost:9090/targets 에서 `drive-api` 가 UP, Grafana "Drive APM 개요" 에 `env` 값이 보인다.

## 2. 실행 — `run-minspec.ps1`

```powershell
cd C:\intelliJProject\klmin-drive\observability\k6
.\run-minspec.ps1 -TestId perf_1-120 -Rate 120 -Duration 3m
```
```powershell
.\run-minspec.ps1 -TestId perf_1-u500 -Mode users -Vus 500 -Ramp 1m -Duration 4m -Note "think time 3~10초"
```

| 인자 | 뜻 | 기본값 |
|---|---|---|
| `-TestId` | 회차 이름. k6 지표의 `testid` 라벨이자 결과 폴더 이름. **매번 새로** | (필수) |
| `-Mode` | `rate` = 고정 도착률(초당 `-Rate` 요청, think time 없음) / `users` = 고정 동시 사용자 `-Vus` 명 | `rate` |
| `-Duration` | 측정 시간(setup 로그인 시간 제외) | `3m` |
| `-Env` | Grafana 링크에 넣을 `env` 값(1-1 의 `DRIVE_ENV`) | `perf_1` |
| `-Script` | 시나리오 파일 | 이 폴더의 `minspec.js` |
| `-Note` | 기록에 남길 메모(바꾼 설정 등) | |

- 시나리오 동작 비율: 목록 35, 상세 10, 최근 10, 검색 10, 업로드 8, 다운로드 7, 즐겨찾기 5, 공유 5, 트리 5, 이름 변경 3, 삭제 2
- 시작하면 사용자 1,000명을 먼저 로그인시킨다(약 20~30초, 측정에서 뺀다).
- 판정 기준(SLO): 가벼운 조회 p95 < 1s, 검색·트리 p95 < 2s, 전체 p99 < 3s, 서버 에러율 < 1%. 넘으면 k6 종료 코드가 0 이 아니다.

스크립트는 k6 를 돌린 뒤 `results/<날짜>-<TestId>/` 에 남긴다.

| 파일 | 내용 | git |
|---|---|---|
| `run.md` | 조건·시작/측정 시작/종료 시각·**이 구간 고정 Grafana 링크**·k6 동작별 p50/p95/p99 | 커밋 |
| `k6.log` | k6 콘솔 출력 전체 | 커밋 |
| `summary.json` | k6 handleSummary 전체(1MB 넘음) | 제외(`results/.gitignore`) |

측정 시작 시각은 k6 로그의 `setup: N/1000 users ready` 시각에서 읽는다. 그래서 APM 링크는 로그인 폭주를 빼고 측정 구간만 보여 준다.

## 3. 그 구간 남기기

### 3-1. 고정 시간 링크 — 자동, 14일

`run.md` 의 링크는 `from`·`to` 가 숫자(밀리초)로 박힌 주소라 언제 열어도 그 구간이 나온다. 데이터는 아래 기간 동안 남는다.

| 저장소 | 보관 | 설정 |
|---|---|---|
| Prometheus(지표·k6 결과) | 15일 또는 20GB | `docker-compose.yml` `PROMETHEUS_RETENTION`·`PROMETHEUS_RETENTION_SIZE` |
| Tempo(트레이스) | 14일 | `tempo/config.yaml` `block_retention` |
| Loki(로그) | 14일 | `loki/config.yaml` `retention_period` |

- "Drive 최소사양 측정" 은 `var-testid` 로 그 회차만 거른다. 회차 목록 드롭다운에서 다른 회차를 골라 비교할 수 있다.
- "Drive APM 개요" 는 `testid` 가 없다(앱 지표에는 k6 라벨이 없다). 시간으로만 나눈다. 그래서 **회차를 겹쳐 돌리지 않는다.**
- Grafana 화면에서 직접 고정하려면 시간 선택기에서 구간을 고른 뒤 Share → Link → "Lock time range"(상대 시간 `now-30m` 을 절대 시각으로 바꿈).

### 3-2. Grafana 스냅샷 — 손으로, 지울 때까지

데이터를 대시보드와 함께 Grafana DB(`grafana-data` 볼륨)에 복사해 둔다. 보관 기간이 지나 원본이 지워져도 남는다.

1. `run.md` 의 링크로 대시보드를 연다. admin 등 **로그인한 상태**로 한다(익명 접속으로는 스냅샷 만들기가 막힐 수 있다).
2. 자동 새로고침을 끈다(링크에 `refresh=` 가 들어 있다). 접힌 행("트레이스 상세")은 쿼리를 안 돌리므로, 남기려면 펼쳐서 데이터가 뜬 뒤 찍는다.
3. 오른쪽 위 **Share → Share snapshot** → 이름에 TestId, 만료 "Never" → **Publish snapshot**(로컬 저장).
   - 외부(snapshots.raintank.io)로 게시하는 버튼은 누르지 않는다. 내부 지표·트레이스가 외부 서버로 나간다.
4. 나온 주소(`/dashboard/snapshot/...`)를 `run.md` 의 "메모" 줄이나 아래에 적는다.

스냅샷에서는 이렇게 된다.
- 그래프·표·XLog 점은 그대로 보인다. 시간 범위·변수는 바꿀 수 없다(찍은 값 그대로).
- 클릭으로 다른 데이터를 불러오는 것은 동작하지 않는다(트레이스 상세 다시 열기, exemplar → 트레이스, API 필터 링크). 특정 트레이스를 남기려면 그 트레이스를 연 상태로 찍는다.
- 목록: Dashboards → Snapshots. 지우기 전까지 남는다.

### 3-3. Grafana 주석 — 선택

`$env:GRAFANA_TOKEN` 에 서비스 계정 토큰(Editor)을 넣고 실행하면, 스크립트가 측정 구간에 주석(태그 `k6`, TestId)을 단다.
다른 대시보드에서도 그 구간이 띠로 보여, 나중에 "언제 돌렸더라" 를 찾기 쉽다.

```powershell
$env:GRAFANA_TOKEN = "<Administration → Service accounts 에서 만든 토큰>"
.\run-minspec.ps1 -TestId perf_1-120 -Rate 120 -Duration 3m
```

토큰은 파일·git 에 남기지 않는다. 대시보드에 띠로 보이게 하려면 그 대시보드 설정 → Annotations 에 Grafana 주석(태그 `k6`) 쿼리를 추가한다.

## 4. 측정 뒤에 볼 것

| 어디서 | 무엇을 |
|---|---|
| `run.md` k6 요약 | `server_err`, `dropped`, 동작별 p95. `SLO: PASS/FAIL` |
| Drive 최소사양 측정 | TPS·VU·에러율·동작별 p95 시간 흐름, 같은 화면의 서버 CPU·힙·Hikari·PG |
| Drive APM 개요 | 5xx 비율·에러 요청 XLog(빨간 점) → 점 클릭 → "트레이스 상세" 행 펼치기 → 어느 span 에서 실패했는지 |
| Drive APM 개요 · 동시성·병목 | Tomcat 바쁜 스레드·Hikari 대기·S3 커넥션 대기·다운로드 스트림 거절 — 어디서 줄이 섰는지 |
| Drive APM 개요 · 프로파일 | CPU 를 많이 쓴 메서드(불꽃 그래프). 튄 구간을 드래그해 좁힌다 |
| 앱 로그 | `C:/log/drive/backend/drive-server.log` 또는 대시보드 "WARN · ERROR 로그" |

자주 보는 것:
- 업로드 503 + 로그 `Upload body rejected — all 50 upload permits busy` — 업로드 동시 처리 상한(`UploadConcurrencyLimitFilter`). 측정 시작 직후 VU 가 몰릴 때 몇 건 나온다
- 에러 XLog 가 비어 있으면 정상. PATH 모드 비동기 다운로드 뒤 `/error` 500(2026-12-02 수정)이 다시 보이면 회귀다

## 5. 최소사양 스윕 — `run-sweep.ps1` (KPI 용 "N vCPU 에서 몇 TPS")

`run-minspec.ps1` 은 떠 있는 앱(CPU 제한 없음)에 부하를 한 번 주는 도구다. 사양 수치가 필요하면 이 스크립트를 쓴다.
앱을 직접 띄우면서 vCPU·힙을 묶고, 도착률을 단계별로 올려 SLO 를 지키는 최대 TPS 를 찾는다.

### 5-1. 실행

준비는 1-1(관측 스택)과 1-2(데이터)만 있으면 된다. 앱은 스크립트가 띄우므로 IntelliJ 앱은 끈다(8082 가 비어 있어야 한다).

```powershell
cd C:\intelliJProject\klmin-drive\DriveAPI
mvn -q -Dfrontend.skip=true -DskipTests package          # 측정할 코드로 jar 를 만든다(DriveAPI/target 의 최신 jar 를 쓴다)
cd ..\observability\k6
.\run-sweep.ps1 -SweepId 2c-1203                           # 2 vCPU · 힙 2GB · 85,120,145,170 TPS 각 3분 (약 20분)
```

| 옵션 | 기본값 | 뜻 |
|---|---|---|
| `-SweepId` | (필수) | 결과 폴더·Grafana testid 이름. 단계별 testid 는 `<SweepId>-r<TPS>` |
| `-Cpus` | 2 | 앱 vCPU. JVM `-XX:ActiveProcessorCount` + 프로세스 CPU affinity(논리 CPU 0..N-1) |
| `-HeapMb` | 2048 | 앱 힙(`-Xms`=`-Xmx`). 힙만 묶는다 — 프로세스 전체 메모리는 이보다 크다 |
| `-Rates` | 85,120,145,170 | 단계별 도착률(초당 시작하는 요청 수). 동시 사용자 수가 아니다 |
| `-Step` | 3m | 단계당 시간 |
| `-WarmRate`, `-WarmDuration` | 40, 2m | 워밍업(JIT·커넥션 풀·캐시). 판정에 넣지 않는다 |
| `-DbCpus`, `-DbMemGb` | 4, 4 | loadtest-db 컨테이너 상한(`docker update`). 0 이면 손대지 않는다 |
| `-StorageCpus`, `-StorageMemGb` | 2, 2 | loadtest-storage 컨테이너 상한 |
| `-Jar` | DriveAPI/target 최신 | 다른 jar 로 잴 때 |
| `-NoReset` | 끔 | DB 를 되돌리지 않고 이어서 잰다 |
| `-ResetBase` | 끔 | 기준 스냅숏을 지금 `drive_load` 로 다시 만든다(다시 시딩한 뒤) |
| `-Profiler` | 끔 | Pyroscope 에이전트를 붙인다. 측정 CPU 에 부담이 더해지므로 KPI 측정에는 끈다 |
| `-KeepApp` | 끔 | 끝나고 앱을 띄워 둔다 |

순서: 컨테이너 켜기·상한 → `drive_load` 를 `drive_load_base` 로 되돌리기 → 앱 기동(8082/8091) → 워밍업 → 단계별 k6.
판정은 SLO(지연·서버 에러) 통과에 더해 목표 도착률을 실제로 처리했는지(dropped 0, 실제 TPS ≥ 목표의 98%)까지 본다.
어떤 단계가 FAIL 이면 직전 PASS 와의 중간값을 한 번 더 재고 멈춘다(120 PASS, 145 FAIL → 132).

- **기준 스냅숏**: 처음 실행할 때 `drive_load_base` 가 없으면 그때의 `drive_load` 를 복사해 만든다. 깨끗한 상태로 재려면 1-2 로 다시 시딩한 뒤 `-ResetBase` 로 한 번 돌린다.
- 스케줄러 배치는 끈다 — 물리 삭제가 돌면 DB 를 되돌린 뒤 스토리지 객체가 없는 파일이 생긴다.
- k6 는 E코어(논리 16-27)에 고정해 앱 코어와 겹치지 않게 한다. DB·스토리지 컨테이너는 Docker Desktop VM 안이라 코어를 고정하지 못한다.
- 측정 중에는 IntelliJ 빌드·색인 같은 무거운 작업을 하지 않는다(같은 PC CPU 를 나눠 쓴다).
- 앱 포트가 8082/8091 이라 Alloy 수집은 평소 loadtest 와 같다. 앱에는 `--DRIVE_ENV=<-Env>` 를 넘겨 트레이스 환경을 지표·Grafana 링크와 맞춘다(1-1). Grafana 는 따로 설정할 것이 없다.

### 5-2. 결과와 Grafana

`results/<날짜>-sweep-<SweepId>/summary.md` 에 조건 표, 단계별 표(실제 TPS·조회/검색 p95·p99·전체 p99·서버 에러·dropped·API CPU·PG CPU·판정), 결론("SLO 를 지킨 최대 도착률")과 단계별 Grafana 고정 링크가 남는다.
단계별 k6 원문은 `<testid>.log`, 앱 콘솔은 `app.log`, GC 로그는 `gc.log`.

Grafana: summary.md 의 단계별 "보기" 링크를 연다 — "Drive 최소사양 측정" 이 그 단계 testid·구간으로 열린다. 대시보드에서 직접 고를 때는 상단 "회차"(testid)에서 `<SweepId>-r120` 처럼 고른다.

KPI 자료:
- 결론 한 줄 + summary.md 의 조건 표와 단계별 표
- 사진: 통과한 최대 단계의 "Drive 최소사양 측정" 화면 1장(목표 TPS 를 꾸준히 처리, 에러 0, 자원 여유), 처음 무너진 단계 1장(어디서 한계가 오는지 — PG CPU·Hikari 대기·p95)
- 한 PC 에서 코어를 나눠 흉내 낸 측정이라는 점을 함께 적는다

## 6. 끝나고

- 앱을 내리고 평소 DriveAPI 로 돌아간다.
- `observability/.env` 의 `DRIVE_ENV` 를 원래 값(`local`)으로 돌리고 Alloy 만 다시 띄운다(새 터미널).
- `results/<날짜>-<TestId>/` 를 남길 회차만 커밋한다. 시험 삼아 돌린 회차는 지운다.
