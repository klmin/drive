# nginx — 화면(정적 파일)과 백엔드 프록시

Stowbase 설치본의 앞단이다. 화면(`StowbaseFront` 정적 빌드)을 직접 내주고, 백엔드 경로만 `stowbase` 컨테이너로 넘긴다. 설계와 이유는 [프론트 분리 설계](../../../../../docs/design/front-separation.md).

```
브라우저 ── :80 ── nginx ─┬─ 화면: /usr/share/nginx/html (stage-web.sh 가 채운 파일)
                          └─ 백엔드 경로 ── stowbase:8080 (compose 네트워크 안, 호스트에 열지 않음)
```

## 설치·갱신

```bash
# 1) 화면 파일을 html/ 에 놓는다(StowbaseFront 빌드 + 인텔릭트 번들). Node 22.18+ 필요(StowbaseFront/.nvmrc)
./template/nginx/stage-web.sh             # 이미 StowbaseFront/out 이 있으면 --no-build
# 2) 이미지를 만들고 띄운다
docker compose build nginx && docker compose up -d nginx
```

- 화면과 jar 는 **같은 커밋**에서 만든 것을 함께 배포한다.
- 인텔릭트 번들(`intellect/`)은 소스 없이 빌드된 결과만 커밋돼 있다. 역할 헤더 `X-Stowbase-Role` 과 세션 키 `stowbaseApiKeySession` 은 이름 변경 때 번들에서 바로 고쳤다 — 원본에서 다시 빌드해 넣을 때 원본도 이 이름을 쓰는지 확인한다. `stage-web.sh` 가 `html/intellect` 로 복사한다.
- `html/` 은 빌드 산출물이라 저장소에 넣지 않는다(`.gitkeep` 만 있다). 비어 있으면(`index.html`·`404.html`·`intellect/index.html` 이 없으면) 이미지 빌드가 실패한다.
- `stowbase` 만 다시 만들어도(jar 교체) nginx 는 재시작하지 않아도 된다.

## 파일

| 파일 | 하는 일 |
|---|---|
| `conf.d/stowbase.conf` | 서버 블록 — 백엔드 경로 정규식, 테넌트 경로(`/t/{slug}/…`) 화면 매핑, 정적 캐시, 404 |
| `stowbase/proxy.conf` | 프록시 공통 — 전달 헤더, 업로드 본문 상한·버퍼링·타임아웃 |
| `stowbase/html-headers.conf` | HTML 응답 헤더 — `no-cache`, `nosniff`, Referrer-Policy, frame-ancestors |
| `15-stowbase-frame-ancestors.sh` | 컨테이너 시작 때 `STOWBASE_EMBED_ALLOWED_ORIGINS` 로 frame-ancestors 헤더 파일을 만든다 |
| `stage-web.sh` | 화면 파일을 `html/` 에 놓는다 |
| `intellect/` | 인텔릭트 화면의 빌드 결과(커밋됨, 손으로 고치지 않는다) |
| `test/run.sh` | 가짜 백엔드로 설정을 검사한다(Docker 필요, 실제 백엔드·화면 빌드 없이) |

## 백엔드 경로

아래 경로(앞에 `/t/{slug}` 가 붙어도)만 백엔드로 간다. 나머지는 모두 정적 파일이고, 없으면 `404.html` 이다.

`/api` · `/mcp` · `/oauth2` · `/connect/register` · `/.well-known` · `/branding/images`

슬러그는 백엔드 규칙(소문자 서브도메인 형식)의 문자 `[a-z0-9.-]` 만 받는다. 대문자·그 밖의 문자가 든 `/t/…` 는 404 다(백엔드도 없는 테넌트로 본다).

**`/api` 밖에 컨트롤러 경로를 새로 만들면** `conf.d/stowbase.conf` 의 정규식에도 넣는다. 빠뜨리면 `StowbaseAPI` 의 `NginxBackendPathsTest` 가 실패한다.

## 설정값

| 항목 | 값 | 이유 |
|---|---|---|
| `STOWBASE_EMBED_ALLOWED_ORIGINS` | 기본 `*`, 쉼표 구분 | 화면을 iframe 으로 넣을 수 있는 origin. 항목에는 CSP 소스 문자(영숫자 `* : / . _ - ' [ ]`)만 쓴다 — 따옴표·`;`·`$` 가 있으면 nginx 가 뜨지 않는다. compose 가 `stowbase`·`nginx` 에 **같은 값**을 넘긴다 — `docker-compose.yml` 옆 `.env` 나 셸 환경변수로 지정하고, `stowbase` 의 `env.sh` 에는 넣지 않는다(넣으면 nginx 와 달라진다) |
| `client_max_body_size` | `0`(상한 없음) | Apache 때와 같다. 청크 파트(기본 16MB, 5TB 파일이면 약 525MB)와 단일 요청 업로드(외부 API 는 단일 요청뿐이라 파일 크기 그대로)가 지나가야 한다. 크기는 백엔드가 테넌트 정책·절대 상한으로 판단한다. nginx 기본 1MB 그대로면 업로드가 전부 413 |
| `proxy_request_buffering off` | | 파트를 디스크에 다 받은 뒤 넘기지 않게 |
| `proxy_buffering off` | | 다운로드를 그대로 흘려보낸다(디스크 임시 파일·지연 없음) |
| `proxy_read_timeout`·`proxy_send_timeout` | `300s` | 큰 파일 complete(스토리지에서 파트 조립)는 응답이 늦다 |
| `client_body_timeout` | `60s` | 본문 수신이 멈춘 연결을 정리한다. 읽기 사이 간격만 본다(Apache `mod_reqtimeout` 같은 최소 속도는 없다) |
| `access_log … stowbase` | | 접근 로그에서 쿼리 전체와 공유 링크 경로의 토큰을 `***` 로 가린다(주소·Referer). 끝의 `upstream…` 은 백엔드 주소·상태·시간(연결/응답 헤더/전체)·본문 크기(받은 것/`Content-Length`)다 |
| `error_log … crit`(백엔드 경로만) | | 백엔드가 응답하지 못하면 nginx 는 요청 주소를 토큰째 오류 로그에 남기고 형식을 바꿀 수 없다. 그래서 `error` 수준은 남기지 않고 접근 로그로 본다(아래 표). 포트·파일 디스크립터 고갈 같은 `crit` 이상은 진단에 필요해 주소째 남는다 |
| upstream `resolve`·`keepalive_timeout 15s` | | `stowbase` 컨테이너를 다시 만들어 IP 가 바뀌어도 nginx 재시작 없이 따라간다(Docker 내장 DNS 127.0.0.11, 10초). 유휴 연결은 Tomcat(20초)보다 먼저 닫아 닫히는 연결에 요청을 보내지 않는다 |

백엔드 장애를 접근 로그로 구분하는 법(재사용하던 연결이 끊기면 nginx 가 한 번 더 시도해 값이 `502, 502` 처럼 쉼표로 이어진다 — 마지막 값을 본다):

| 상태 | `upstream` 값 | 원인 |
|---|---|---|
| 502 | `upstream="stowbase_api"` | `stowbase` 이름을 찾지 못함 — 컨테이너가 내려갔거나 없다 |
| 502 | 주소가 있고 연결 시간이 `-` | 연결 거부 — 컨테이너는 있는데 백엔드가 아직 뜨지 않았거나 죽었다 |
| 502 | 연결 시간이 있고 헤더 시간이 `-` | 연결 뒤 실패 — 백엔드가 응답 전에 끊었거나 응답 헤더가 너무 크다(백엔드 로그로 구분) |
| 504 | 연결 시간이 `-` | 연결 시간 초과(60초) — 컨테이너가 막 내려간 직후 |
| 504 | 연결 시간이 있음 | 응답 시간 초과(300초) |
| 200·206 | `upstream_bytes` 의 앞이 뒤보다 작음 | 전송 중 끊김 — 사용자가 취소한 경우도 같으니 백엔드 로그를 함께 본다 |

업로드 크기 계산은 [업로드 세션 현재 구현](../../../../../docs/design/upload-session-as-built.md) §3.5.

## 테넌트 주소 — DNS·인증서

테넌트는 기본으로 호스트로 가린다(`STOWBASE_TENANT_RESOLUTION_MODE=SUBDOMAIN`). 베이스 도메인이 `drive.example.com` 이면 슈퍼관리자 화면은 그 주소로, 테넌트 `acme` 는 `acme.drive.example.com` 으로 연다. 설치 전에 준비할 것:

- **DNS** — `drive.example.com` 과 `*.drive.example.com` 이 모두 이 서버(앞단 LB 가 있으면 LB)를 가리킨다
- **인증서** — 두 이름을 모두 담은 와일드카드 인증서. TLS 는 앞단에서 끝내고 `X-Forwarded-Proto` 를 넘긴다. `*.example.com` 인증서는 `acme.drive.example.com` 에 맞지 않는다(와일드카드는 한 단계만)
- **앞단 LB** — `Host` 를 바꾸지 않고 넘긴다. 바꾸면 테넌트를 찾지 못한다
- 이 nginx 는 `server_name` 을 가리지 않으므로 테넌트를 늘려도 설정을 고치지 않는다
- 로그인 쿠키는 테넌트 호스트에만 저장된다. 앞단에서 쿠키의 `Domain` 을 상위 도메인으로 바꾸지 않는다 — 다른 테넌트로 로그인 정보가 전송된다

와일드카드 DNS·인증서를 준비하기 어려운 내부망(IP 로 접속하는 곳 포함)은 `STOWBASE_TENANT_RESOLUTION_MODE=PATH` 로 설치한다. 모든 테넌트가 한 호스트를 쓰고 `drive.example.com/t/acme/` 로 연다.

## 전달 헤더와 클라이언트 IP

- `Host`·`X-Forwarded-Host` 는 브라우저가 보낸 Host(포트 포함) 그대로, `X-Forwarded-Proto`·`X-Forwarded-Port` 는 앞단이 보낸 값이 있으면 그 값, 없으면 nginx 가 받은 값이다. 백엔드는 이 값으로 OAuth issuer·MCP 메타데이터·공유 링크 주소를 만든다.
- `X-Forwarded-For` 는 **덮어쓴다**(`$remote_addr`). 클라이언트가 넣은 값을 백엔드가 믿지 않게 하려는 것이다.
- 앞에 로드밸런서가 있으면 `conf.d/stowbase.conf` 위쪽의 `set_real_ip_from <LB 대역>; real_ip_header X-Forwarded-For;` 주석을 풀고 LB 대역을 넣는다. 그래야 `$remote_addr` 가 LB 가 아닌 사용자 IP 가 된다.

## 확인

```bash
# 설정 검사(가짜 백엔드)
bash template/nginx/test/run.sh

# 설치 후 — 화면·API·MCP 메타데이터
curl -s -o /dev/null -w '%{http_code}\n' http://<주소>/drive/                       # 200
curl -s -o /dev/null -w '%{http_code}\n' http://<주소>/api/v1/auth/me                # 401(백엔드가 답함)
curl -s http://<주소>/.well-known/oauth-authorization-server | head -c 80            # issuer 가 외부 주소
curl -sI http://<주소>/drive/ | grep -i content-security-policy                     # frame-ancestors

# 20MB 파트가 지나가는지 — 413 이면 본문 상한 문제, 401·403·400 이면 정상(백엔드가 답함)
head -c 20971520 /dev/zero > /tmp/part.bin
curl -s -o /dev/null -w '%{http_code}\n' -X PUT -H 'Content-Type: application/octet-stream' --data-binary @/tmp/part.bin \
  http://<주소>/api/v1/uploads/00000000-0000-0000-0000-000000000000/parts/1
```

## 되돌리기

jar 에는 화면이 없다(분리 3단계). 문제가 생기면 `stowbase`·`stowbase-web` 이미지를 **함께** 이전 버전 태그로 되돌린다. jar 만 띄우거나 앞단을 Apache(프록시 전용)로 바꾸면 화면이 나오지 않는다.

로그는 `template/logs/nginx`(access.log·error.log).
