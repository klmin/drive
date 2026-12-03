# 최소사양 스윕 2c-1203

SLO 를 지킨 최대 도착률: **170 TPS** (실제 170.0 TPS)

## 조건

| 항목 | 값 |
|---|---|
| 앱 | 2 vCPU (논리 CPU 0-1 affinity + ActiveProcessorCount), 힙 2048MB (G1) |
| 앱 빌드 | Thinkfree-Drive-2.0.0_202612031435.jar (klmin-drive 1242edb) |
| DB (PostgreSQL 컨테이너) | 4 vCPU / 4GB |
| 스토리지 (RustFS 컨테이너) | 2 vCPU / 2GB |
| 부하 | k6 고정 도착률(think time 없음), 단계당 3m, 워밍업 40 TPS 2m |
| 시나리오 | `C:\intelliJProject\klmin-drive\observability\k6\minspec.js` (실사용 비율로 섞은 조회·검색·업로드·다운로드 등) |
| SLO | 가벼운 조회 p95 < 1s, 검색·트리 p95 < 2s, 전체 p99 < 3s, 서버 에러율 < 1% |
| DB 초기 상태 | 기준 스냅숏 drive_load_base 에서 복원 |
| 실행 | 2026-12-03 15:01 ~ 15:20 |
| 측정 환경 | 한 PC(i7-14700)에서 코어를 나눠 사양을 흉내 낸 측정. 앱·k6 는 Windows 네이티브, DB·스토리지는 Docker Desktop |

## 단계별 결과

| 목표 TPS | 실제 TPS | 조회 p95 / p99 | 검색·트리 p95 / p99 | 전체 p99 | 서버 에러 | dropped | API CPU (할당 대비) | PG CPU (100%=1코어) | 판정 | Grafana |
|---|---|---|---|---|---|---|---|---|---|---|
| 85 | 85.0 | 60ms / 166ms | 64ms / 171ms | 294ms | 0.00% | 0 | 38% | 65% | PASS | [보기](http://localhost:3300/d/drive-min-spec/?from=1796277872583&to=1796278169037&var-testid=2c-1203-r85&var-env=perf_1&var-db=drive_load) |
| 120 | 120.0 | 70ms / 156ms | 70ms / 154ms | 377ms | 0.00% | 0 | 52% | 108% | PASS | [보기](http://localhost:3300/d/drive-min-spec/?from=1796278109478&to=1796278398045&var-testid=2c-1203-r120&var-env=perf_1&var-db=drive_load) |
| 145 | 145.0 | 143ms / 424ms | 147ms / 422ms | 786ms | 0.00% | 0 | 57% | 130% | PASS | [보기](http://localhost:3300/d/drive-min-spec/?from=1796278338532&to=1796278631052&var-testid=2c-1203-r145&var-env=perf_1&var-db=drive_load) |
| 170 | 170.0 | 178ms / 383ms | 182ms / 356ms | 1253ms | 0.19% | 0 | 68% | 165% | PASS | [보기](http://localhost:3300/d/drive-min-spec/?from=1796278571562&to=1796278865838&var-testid=2c-1203-r170&var-env=perf_1&var-db=drive_load) |

- 워밍업 `2c-1203-warm`: SLO: PASS (판정에 넣지 않음)
- 스윕 전체 구간: http://localhost:3300/d/drive-min-spec/?from=1796277667293&to=1796278867072&var-env=perf_1&var-db=drive_load
- Grafana 링크는 Prometheus 15일·Tempo/Loki 14일 동안 유효하다. KPI 사진은 통과한 최대 단계와 처음 무너진 단계의 "Drive 최소사양 측정" 화면을 찍는다

## SLO 판정 원문

- `2c-1203-r85`: SLO: PASS
- `2c-1203-r120`: SLO: PASS
- `2c-1203-r145`: SLO: PASS
- `2c-1203-r170`: SLO: PASS
