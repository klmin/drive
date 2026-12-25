# 분산 환경·대용량 트래픽 남은 작업

설계·결정 이유는 [../design/scaling-strategy.md](../design/scaling-strategy.md). 여기는 할 일만. 위에서부터 한다.

## A. Redis 없이 할 수 있는 것

- [x] **업로드 동시 상한(세마포어)** — 설계 §3-3, PR #96
  - `UploadConcurrencyLimitFilter`: 파트 PUT·단일 업로드 POST(외부 API `/api/public/v1/files` 포함), WAS 당 `stowbase.upload.max-concurrent-bodies`(기본 50), 넘치면 본문 읽기 전 503 + `Retry-After` + `Connection: close`
  - WebOffice 저장(`PUT /api/v1/tfo-http-storage/**`)은 뺐다 — WebOffice 가 503 에 다시 보내는지 확인되지 않음
  - 프론트: 청크 파트는 503·429 에 약 1분까지(지터, `Retry-After` 이상), 단일 업로드는 1·2·4초 재시도. 본문을 다 보낸 뒤 끊긴 단일 업로드는 다시 보내지 않음(파일 중복)
  - k6 `abuse-parts.js` 재측정: Tomcat 바쁜 스레드 200 → 104, S3 연결 128 → 52, 정상 업로드 실패 0. **피해 사용자 목록 지연은 그대로**(같은 PC 의 네트워크 경로로 추정, D 에서 다른 머신으로 확인)
- [x] **로그인 잠금** — 설계 §3-5, PR #98
  - V10 `tb_user.login_failed_at`(기존 실패 행은 마이그레이션 시각으로 채움), 비교 전 조건부 원자 카운트(`UPDATE … RETURNING`, 별도 트랜잭션), 15분 뒤 자동 해제, 비밀번호가 맞으면 MFA 전에 바로 초기화
  - 인증 없이 부르는 재설정 링크 요청이 실패 횟수를 0 으로 만들던 우회를 없앰
  - 동시 20회 → 비교 5번(`LoginAttemptConcurrencyIntegrationTest`)
- [x] **IP 헤더 위조 차단** — 설계 §3-4 전제, PR #97
  - `IpUtil` 이 클라이언트가 보낸 `X-Forwarded-For` 등 헤더를 그대로 믿어 IP 접근 제한·감사 로그 IP 를 위조할 수 있었다 → `getRemoteAddr()` 만(Tomcat RemoteIpValve 가 신뢰 프록시의 XFF 로 채움)
  - 남은 것: 사용자 PC 도 사설망인 설치처는 `SERVER_TOMCAT_REMOTEIP_INTERNALPROXIES` 를 프록시 주소로 좁혀야 한다(`ENV_VARIABLES.md` §1-2). 설치기 기본값은 그대로
- [x] **API Key `last_used_date` 쓰기 줄이기** — PR #99
  - 인증 조회에서 읽은 값이 1분 안이면 건너뜀 + UPDATE 조건 `last_used_date < now-1분`. 같은 키 100번에 UPDATE 1번
- [x] **IP 정책·접근 제한 설정 Caffeine 캐시** — 설계 §3-1, PR #100
  - `AccessPolicyCache` 키 `tenantSeq + role`, TTL 30s, 정책·사용 여부·테넌트 삭제 시 로컬 무효화 + 커밋 뒤 한 번 더. 다른 WAS 는 B 의 무효화 전까지 최대 30초 늦음
- [x] **`CachedTenantNameResolver` 를 Caffeine TTL 로** — PR #101 (5분, 최대 1만 건)
- [x] **Tomcat `connection-timeout`** — 20s(`STOWBASE_TOMCAT_CONNECTION_TIMEOUT`). 요청 줄 대기이자 본문 읽기 한 번의 상한이라 바이트를 멈춘 연결은 끊기고 업로드 허가 반납(내장 Tomcat 테스트). 조금씩 흘려 보내는 연결은 읽기마다 시계가 다시 돌아 못 막는다 — Apache `mod_reqtimeout`(본문 최소 500B/s, 이미지 기본)이 막고, Apache 없이 노출하는 배포는 앞단에 같은 설정 필요
- [x] **MCP 로깅 필터 본문 무제한 읽기** — 미리 읽지 않고 다운스트림(인증 뒤 MCP 전송)이 읽는 대로 앞 64KB 만 복사. 인증 거절이면 본문을 읽지 않음
- [x] **OIDC 캐시 만료** — 디스커버리 1시간 TTL + 토큰 교환·ID Token 검증 실패 시 버리고 다시 받기, RestClient·디코더 6시간 미사용 만료, 모두 최대 1000. 디코더 키에 issuer 추가(검증기가 issuer 를 품는데 키에 없었다). JWK 키 회전은 Nimbus 가 모르는 kid 에서 다시 받음

## B. Redis 도입 (선택 구성요소, `redis | db | local` 스위치)

- [x] **Redis 연결·스위치 골격** — 설계 §2-3, PR #102. `stowbase.redis.enabled`(기본 false)·`key-prefix`, `@ConditionalOnStowbaseRedis`, 기동 시 PING·`maxmemory-policy` 경고, 지표 `stowbase_redis_up`
  - `management.health.redis` 는 Redis 를 켠 설치처도 **끈다** — 켜면 Redis 장애 때 health DOWN → LB·k8s 가 WAS 를 빼서 전체 장애가 된다. 경보는 `stowbase_redis_up` 으로
- [x] **캐시 무효화 pub/sub** — 설계 §3-1, PR #103
  - `CacheInvalidationBroadcaster`(커밋 뒤 PUBLISH `<prefix>cache-invalidate`, payload `보낸WAS:캐시이름:키`), 캐시가 `LocallyInvalidatable` 구현 — 호출부는 그대로
  - 구독 컨테이너는 기동 때 바로 시작하지 않는다 — Redis 에 닿지 않으면 첫 구독 예외로 앱 기동이 실패했다. 뒤에서 5초마다 시도
  - 확인: Testcontainers Redis 로 컨텍스트 2개, 1초 안 반영. Redis 없이도 기동
- [x] **JWT 블랙리스트 Redis 조회** — 설계 §3-2, PR #104 (아래는 처음 계획 — 구현은 계획대로, SET·표시 키 삭제가 모두 실패했을 때의 통과 창은 #285 에서 줄임)
  - 찾은 것: Redis 를 켜면 로그아웃 전 "이미 있나" 확인이 사본으로 답해 같은 트랜잭션의 두 번째 INSERT 가 유니크 위반 → 저장 직전 DB 확인으로 멱등
  - 어디: `BlacklistTokenFindService` 구현(Redis → 오류 시 DB), 로그아웃 시 DB + afterCommit Redis SET(TTL = 토큰 남은 만료), 재적재 완료 표시 키(없으면 DB 조회), 1분 주기 동기화(ShedLock)
  - Redis `maxmemory-policy noeviction` 을 설치 문서·설치기에 고정 — 밀려나면 로그아웃 토큰이 통과
  - 끝 기준: Redis 정지·재시작(데이터 유실)·SET 실패 각각에서 로그아웃 토큰이 거절됨
- [x] **rate limit(Bucket4j + Redis)** — 설계 §3-4
  - [x] 로그인 전 화면(사용자·관리자·슈퍼관리자 로그인: IP 분당 100·아이디 분당 10, 익명 로그인: IP 분당 30) — PR #105. Redis 장애는 통과 대신 WAS 메모리 버킷으로 계속
  - [x] 익명 DCR(`/connect/register`) IP 별 등록 제한을 공용 RateLimiter 로(WAS 별 메모리 카운터 → Redis 켜면 합산). 메모리 버킷은 규칙 기간(DCR 1시간)보다 먼저 버리지 않게
  - [x] MFA 코드 확인(로그인 2단계·첫 설정, 사용자 분당 5 — 틀린 MFA 코드는 잠금에 세지 않아 OTP 추측이 무제한이었다), 재설정 링크 메일 요청(계정 15분당 3·IP 분당 20, 설정 화면 본인 요청은 사용자 기준)
  - [x] API Key·MCP — 키 하나당 분당 600(`STOWBASE_RATE_LIMIT_API_KEY_PER_KEY`), MCP OAuth 는 사용자·클라이언트 하나당. 키를 DB 에서 확인한 뒤·계정 조회 전에 세어 넘은 요청은 DB 를 더 쓰지 않는다. 외부·내부·`/mcp` 체인이 한 버킷. 없는 키는 세지 않음(버킷 생성 방지) — 틀린 키 대량 시도는 앞단 IP 상한 몫
  - [x] 공유 링크 열기(`GET /shares/link/{token}`, 인증 없이 열려 있고 토큰 유효 여부가 응답으로 드러났다) — IP(테넌트별) 분당 60, 로그인 사용자는 사용자 기준, 익명 세션은 모두 같은 익명 계정이라 IP 기준. 익명 로그인 한도와 따로. 토큰은 16자 Base62(SecureRandom)라 추측보다는 대량 조회·DB 부하 방어. 프론트 링크 페이지는 429 면 "접근 실패" 대신 다시 시도 안내
  - [x] 무거운 API → 테넌트 — 전체 검색(목록 `st=ALL`) 사용자 분당 60, zip 다운로드 링크 발급(폴더·여러 항목) 사용자 분당 10, 익명 세션은 IP(테넌트별) 기준. 둘의 합계를 테넌트 분당 3000. 사용자 한도를 먼저 세어 넘긴 요청이 테넌트 몫을 쓰지 않게. zip 은 링크 발급에서 세고(화면에 안내가 뜨게), 토큰 하나는 분당 3번까지만 받게 해 링크 하나로 zip 을 반복 생성하지 못하게(토큰 해시 키, 서명 확인 뒤에만 셈). 프론트 검색·다운로드는 429 면 안내
    - 남은 것: MCP 검색 도구는 이 한도 밖(키 하나당 분당 600 만). 파일 하나 다운로드·폴더 목록은 세지 않음
  - [x] WAS 2대 + LB 에서 합산 확인 — [결과](../../observability/k6/results/2026-12-25-was2/README.md)
  - 끝 기준: 초과 시 429 + `Retry-After`, WAS 2대에서 한도가 합산으로 지켜짐, Redis 장애 시 WAS 메모리 버킷으로 계속(다 통과시키지 않음 — PR #105 에서 바꿈)

## C. 비동기·확장

- [ ] **큰 복사·복원 비동기** — 설계 §3-6, upload-session todo 의 같은 항목과 하나로 처리. 기준 크기 결정, 202 + sessionId, 워커 `SKIP LOCKED`, 프론트 상태 칩 + 폴링
  - 주의: 정리 스케줄러가 COMPLETING 30분(`completing-timeout`)을 넘은 세션을 FAILED 로 바꾸고 ABORT·DELETE 를 등록한다 — 단, 이 제한은 `markCompleting` 이후(조립·커밋)에만 걸린다. 복사 자체는 PENDING 상태에서 돌고 5GiB 초과 멀티파트 복사는 파트마다 갱신 시각을 올리므로 30분을 넘어도 지워지지 않는다. 5GiB 이하 단일 CopyObject 는 갱신이 없어 유휴 제한(1시간)이 한도
- [ ] **DB 커넥션 계획** — WAS 3대 이상 배포 전에 Hikari × 대수 vs `max_connections`, PgBouncer 여부
- [ ] **롤링 배포 종료 시간** — `spring.lifecycle.timeout-per-shutdown-phase`·LB deregistration delay
- [ ] **사용자 인증 정보 캐시** — 키 `userSeq + role`. 비활성화·권한 변경·삭제 무효화가 빠지면 보안 문제라 B 의 pub/sub 이 안정된 뒤
- [ ] **API Key 인증 조회 캐시** — 요청마다 SELECT 2번. 비활성화·재발급·만료일 변경 시 무효화 필수라 사용자 인증 정보 캐시와 같이

## D. 측정

- [x] 세마포어 재측정 — PR #96(k6 README "업로드 동시 상한"). 피해 사용자 지연은 다른 머신에서 다시
- [ ] "k6 300명부터 Hikari 대기가 인증 조회 때문" 은 추정 — A 의 캐시 반영 뒤 같은 시나리오로 확인
- [x] WAS 2대 + LB 측정 — B 의 무효화·rate limit 확인 포함. [결과](../../observability/k6/results/2026-12-25-was2/README.md). 업로드를 섞은 처리량 비교는 스토리지를 다른 머신에 두고 다시
- [ ] 장시간(1~2h)·스파이크, k6 를 다른 머신에서, 테넌트 여러 개
