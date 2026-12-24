# 프론트·백엔드 배포 분리 (nginx)

## 0. 왜, 무엇을

> 3단계까지 구현했다 — jar 는 API 만 담고 화면은 nginx 만 서빙한다. 아래 0·1절은 분리하기 전 상태의 기록이다.

지금은 `bootJar` 가 StowbaseFront 정적 export(`out/`)를 jar 의 `static/` 에 넣고, Spring(Tomcat)이 화면 파일까지 서빙한다. 앞단에는 설치본(Stowbase)의 Apache httpd 가 프록시로만 서 있다.

| 문제 | 예 |
|---|---|
| 화면만 고쳐도 백엔드를 다시 빌드·재기동한다 | 문구 하나를 고쳐도 jar 를 다시 만들어야 하고, 재기동하면 진행 중인 업로드·다운로드 연결이 끊긴다 |
| 백엔드 빌드에 Node 가 필요하다 | Gradle node 플러그인이 Node 배포본을 받는다(클라우드 세션에서 9분). 외부망이 없는 빌드 환경에는 따로 준비해야 한다 |
| 정적 파일이 Tomcat 스레드를 쓴다 | 화면 자산 요청이 API 와 같은 스레드 풀을 나눠 쓴다. 압축·캐시도 앱 코드(`StaticResourceConfig`)가 처리한다 |

정적 export 는 서버 런타임이 없으므로 웹서버가 서빙하기에 가장 자연스러운 형태다.

결정
- **nginx 가 화면을 서빙하고, 정해진 백엔드 경로만 프록시한다. 도메인은 하나(같은 origin)로 유지한다.** HttpOnly 쿠키·CORS·테넌트 주소 규칙을 그대로 쓰기 위해서다.
- 설치본의 Apache httpd 를 nginx 로 바꾼다. 프록시와 정적 서빙을 한 곳에서 한다.
- 별도 도메인·CDN(프론트 origin 분리)은 하지 않는다. CORS, 쿠키 도메인, 테넌트 서브도메인을 다시 설계해야 해서 지금은 이득보다 비용이 크다.

### 범위 밖
- 쿠버네티스 ingress 배포(`StowbaseInstaller/kubernetes`): 같은 규칙을 ingress-nginx 로 옮기는 일은 이 작업이 끝난 뒤 따로 한다.
- 프론트 SSR·App Router 전환.

## 1. 지금 Spring 이 화면에 대해 하는 일

nginx 로 옮길 때 빠뜨리면 안 되는 목록이다.

| 하는 일 | 어디서 | 옮긴 뒤 |
|---|---|---|
| 정적 파일 서빙. 확장자 없는 경로는 `x/index.html` → `x.html` 순서로 찾는다 | `StaticResourceConfig` | nginx `try_files` |
| `/_next/static/**`, `/intellect/_next/static/**` 는 1년 immutable 캐시 | `StaticResourceConfig` | nginx `location` |
| HTML·public 파일은 `no-cache` + 내용 해시 ETag. 롤백 때 옛 HTML 을 재검증 없이 써서 ChunkLoadError 가 나는 것을 막는다 | `StaticResourceConfig.contentEtag` | nginx 기본 ETag(§3-2) |
| **모든 응답(화면 포함)에 `Content-Security-Policy: frame-ancestors 'self' <embed.allowed-origins>`**. developers iframe 의 부모 origin 을 이 헤더가 제한한다(프론트는 `event.source === window.parent` 만 본다) | `FrameAncestorsFilter`(서블릿 필터) | nginx 가 같은 헤더를 붙인다(§3-2). 값은 `STOWBASE_EMBED_ALLOWED_ORIGINS` 한 곳에서 만든다 |
| PATH 모드 `/t/{slug}/...` 화면 요청에서 접두를 떼고 같은 HTML 을 준다 | `TenantFilter` + `TenantPathRequestWrapper` | nginx 정규식 `location` |
| `/t/{slug}` (끝 슬래시 없음) → `/t/{slug}/` 302(상대 경로 기준) | `TenantFilter.redirectBareTenantRoot` | nginx `return 302` + `absolute_redirect off` |
| 비활성·없는 테넌트의 화면 요청 → `/error-page?reason=tenant` 302 | `TenantFilter` | **바뀜**(§4) |
| 없는 화면 경로 → `/error-page` 302 | `ApiGlobalExceptionHandler`(`/api` 밖이면 다시 던짐) → `CustomErrorController` | **바뀜**: nginx `404.html`(§4) |
| 정적 번들의 최상위 이름은 테넌트 판별을 건너뛴다 | `StaticBundleIndex` | 필요 없어짐. 정적 요청이 백엔드에 오지 않는다 |

화면 요청에는 Spring Security 체인이 걸리지 않는다. 체인의 matcher 가 `/api/public/**`, `/api/**`, `/mcp`, OAuth2 AS 경로뿐이기 때문이다. IP 제한(`IpAccessFilter`)도 체인 안에만 있다. 그래서 화면에 걸리는 보안 동작은 위 `FrameAncestorsFilter` 하나이고, 나머지 권한 동작은 옮겨도 그대로다.

## 2. 목표 구조

```
브라우저 ──▶ nginx :80
              ├─ 화면·자산(/, /drive/, /_next/…, /t/{slug}/drive/ …) → /usr/share/nginx/html (StowbaseFront out/)
              └─ 백엔드 경로(아래 목록, /t/{slug}/ 접두 포함) → stowbase:8080 (API 전용 jar)
```

- 백엔드로 가는 경로는 **목록으로 정한다**. 목록 밖은 모두 정적 파일로 본다. "정적 파일이 없으면 백엔드로" 같은 fallback 은 두지 않는다. 없는 화면 경로가 백엔드로 새면 화면 대신 백엔드 응답이 보이기 때문이다.
- 백엔드 경로 목록(`/api` 밖에서 응답하는 컨트롤러·필터를 모두 대조한 결과):

| 경로 | 무엇 |
|---|---|
| `/api/` | 내부·외부(`/api/public`) API. SSO 콜백, 웹오피스 HTTP storage, 공유 링크, 로그인·로그아웃도 여기 아래에 있다 |
| `/mcp` | MCP 서버(스트리밍 응답) |
| `/oauth2/` | OAuth2 인가 서버(authorize·token·jwks, `/oauth2/session`, `/oauth2/consent-info`). 화면 `/oauth2-login/`·`/oauth2-consent/` 와는 슬래시까지 비교해 구분한다 |
| `/connect/register` | MCP 동적 클라이언트 등록(RFC 7591, `OAuth2DynamicClientRegistrationController`). AS 메타데이터가 이 주소를 알려 준다 |
| `/.well-known/` | OAuth·OIDC·보호 리소스 메타데이터. RFC 삽입형 `/.well-known/…/t/{slug}` 도 포함된다 |
| `/branding/images/` | 테넌트 파비콘·로고·메일 로고(`BrandingImageController`). 화면과 메일 템플릿이 쓴다 |

- 프록시하지 않는 것:
  - `/swagger-ui/`·`/api-docs`: 운영에서 내보낼지 §8 에서 정한다. 정하기 전까지는 404 다.
  - `/error`: 내부 오류 디스패치용이라 밖에 내보낼 필요가 없다.
  - actuator: 관리 포트(`STOWBASE_MANAGEMENT_PORT`, 기본 8091)에 있어서 지금도 8080 으로는 닿지 않는다.
- WebSocket 엔드포인트는 없다.

## 3. nginx 설정 초안

> 2단계에서 구현했다: `StowbaseInstaller/compose/stowbase/template/nginx`(설정·Dockerfile·`README.md`·`test/run.sh`). 아래 초안과 다른 점:
> - include 파일은 `/etc/nginx/stowbase/` 아래(`proxy.conf`·`html-headers.conf`)에 둔다.
> - frame-ancestors 는 envsubst 템플릿이 아니라 `/docker-entrypoint.d/15-stowbase-frame-ancestors.sh` 가 시작 때 `add_header` 한 줄짜리 include 파일(`/etc/nginx/stowbase/frame-ancestors.conf`)을 만든다(§3-2).
> - PATH 슬러그는 `[^/]+` 가 아니라 백엔드 규칙의 문자 `[a-z0-9][a-z0-9.-]*` 만 받고, `/t/{slug}` 302 는 캡처한 슬러그로 만든다. 디코딩된 `$uri` 를 Location 에 넣으면 `%0d%0a` 로 응답 헤더를 끼워 넣을 수 있다(리뷰에서 재현).
> - 본문 상한은 `1g` 가 아니라 `0`(없음) — Apache 때와 같게 두고 크기는 백엔드가 판단한다. 외부 API 는 단일 요청 업로드뿐이라 상한을 두면 큰 파일 연동이 413 이 된다.
> - upstream 은 `resolve`(Docker DNS)로 다시 해석하고 `keepalive_timeout 15s`(Tomcat 20초보다 짧게)를 둔다. `stowbase` 를 다시 만들어도 nginx 재시작이 필요 없다.
> - 백엔드 설정은 바꾸지 않았다. `port-header` 는 Boot 기본값이 이미 `X-Forwarded-Port` 이고, `internal-proxies` 는 좁힐 필요가 없다(§3-3).

### 3-1. 라우팅

```nginx
upstream stowbase_api { server stowbase:8080; keepalive 32; }   # compose 서비스명

server {
    listen 80;
    root /usr/share/nginx/html;
    absolute_redirect off;     # 302 Location 을 상대 경로로 — 앞단 TLS·포트 매핑에서 scheme·포트가 틀어지지 않게

    # ── 백엔드 경로(접두 없음·PATH 테넌트 접두 둘 다) — §2 목록과 같게 유지 ──
    location ~ ^(/t/[^/]+)?/(api|mcp|oauth2|connect/register|\.well-known|branding/images)(/|$) {
        include /etc/nginx/stowbase-proxy.conf;   # §3-3
        proxy_pass http://stowbase_api;           # URI 를 바꾸지 않는다 — 접두 해석은 백엔드 TenantFilter 몫
    }

    # ── PATH 테넌트: /t/acme → /t/acme/ ──
    location ~ ^/t/[^/]+$ { return 302 $uri/$is_args$args; }

    # ── PATH 테넌트 화면: 접두를 떼고 같은 정적 파일 ──
    location ~ ^/t/[^/]+(/.*)$ {
        set $page $1;
        try_files $page $page/index.html $page.html =404;
        include /etc/nginx/stowbase-html-headers.conf;   # §3-2
    }

    # ── 해시가 붙은 자산(expires 와 같이 쓰면 Cache-Control 이 두 개 나간다 — add_header 만) ──
    location ^~ /_next/static/           { add_header Cache-Control "public, max-age=31536000, immutable" always; }
    location ^~ /intellect/_next/static/ { add_header Cache-Control "public, max-age=31536000, immutable" always; }

    # ── 그 밖의 화면·public 파일 ──
    location / {
        try_files $uri $uri/index.html $uri.html =404;
        include /etc/nginx/stowbase-html-headers.conf;
    }

    error_page 404 /404.html;
}
```

- `trailingSlash: true` 빌드라 화면은 `drive/index.html` 형태다. 현재 Spring 과 같은 순서(`index.html` → `.html`)로 찾는다.
- PATH 모드 화면은 브라우저 주소가 `/t/acme/drive/` 그대로 남는다. 프론트가 `location.pathname` 에서 접두를 역산한다(지금과 같다).
- 정규식 `location` 은 위에서부터 첫 일치로 고른다. 그래서 백엔드 경로를 테넌트 화면 규칙보다 먼저 둔다. `^~` 가 붙은 `/_next/static/` 은 정규식보다 먼저 확정된다.
- `(/|$)` 로 끝을 막아 `/oauth2-login/`·`/api-docs` 가 백엔드 규칙에 걸리지 않게 한다.
- **§2 목록에 경로를 더할 때는 이 정규식도 함께 고친다.** 2단계 PR 에 "백엔드 경로 목록과 nginx 정규식이 같은지" 검사하는 테스트를 둔다(컨트롤러 매핑 중 `/api` 밖의 것을 모아 비교).

### 3-2. 캐시·보안 헤더 (`stowbase-html-headers.conf`)

```nginx
add_header Cache-Control "no-cache" always;
add_header Content-Security-Policy "frame-ancestors ${STOWBASE_FRAME_ANCESTORS}" always;
add_header X-Content-Type-Options "nosniff" always;
add_header Referrer-Policy "strict-origin-when-cross-origin" always;
etag on;
```

- **frame-ancestors**: `FrameAncestorsFilter` 와 같은 값을 붙인다. 설정원은 백엔드와 같은 환경변수 `STOWBASE_EMBED_ALLOWED_ORIGINS` 하나로 둔다(한쪽만 바뀌는 일이 없게).
  - 이 변수는 **쉼표 구분**이고, 필터는 이를 공백으로 이어 붙인다(`String.join(" ", ...)`). CSP 에서 쉼표는 정책 구분자라서 그대로 넣으면 허용한 origin 도 막힌다. 그래서 `envsubst` 로 바로 넣지 않는다.
  - nginx 이미지의 `/docker-entrypoint.d/` 스크립트가 변수를 정규화해 헤더 한 줄을 include 파일로 쓴다(구현: 템플릿 대신 파일 생성). 쉼표 → 공백, 앞뒤 공백 제거, 빈 값이면 `'self'`, 아니면 `'self' <목록>`. 필터와 같은 결과다.
  - 2단계에 "같은 입력에 필터와 nginx 가 같은 헤더를 내는지" 비교하는 사례(빈 값, `*`, 여러 origin)를 둔다.
  - 지금 백엔드 기본값이 `*` 라서 기본 설치는 어디서든 iframe 에 넣을 수 있다. 이 기본값을 바꿀지는 §8 에서 정한다.
- **ETag**: nginx ETag 는 "수정 시각-크기" 다.
  - 브라우저는 ETag 를 같은지 다른지만 비교한다. 롤백으로 파일 시각이 과거로 가도 값이 달라지므로 새로 받는다.
  - Spring 이 내용 해시를 쓴 이유는 "Last-Modified 만 쓰면 과거 시각이 304 로 판정된다" 였다. ETag 가 있으면 브라우저가 If-None-Match 를 우선하므로 nginx 기본 ETag 로 충분하다.
  - 단, 이미지 빌드가 파일 시각을 모두 같은 값으로 고정하면(재현 가능 빌드 등) 크기가 같은 변경을 놓친다. 그래서 시각을 고정하지 않는다.
- **Referrer-Policy**: 백엔드 `IntellectRequestUtil` 이 Referer **경로**로 인텔릭트 요청을 판별한다. 같은 origin 요청에는 `strict-origin-when-cross-origin` 도 전체 URL 을 보내므로 그대로 동작한다. `no-referrer`·`origin` 으로 바꾸면 안 된다.
- **add_header 상속**: 하위 `location` 에서 `add_header` 를 하나라도 쓰면 상위 것을 물려받지 않는다. 그래서 공통 헤더는 include 파일 하나로 두고 location 마다 넣는다. 해시 자산 location 에도 frame-ancestors 가 필요하면 같은 include 를 쓴다(자산은 iframe 문서가 아니라서 보통은 필요 없다).
- **압축**: `gzip on; gzip_types text/css application/javascript application/json image/svg+xml;`.
  - 기본 `gzip_proxied off` 라서 프록시 응답(다운로드·Range)은 압축하지 않는다.
  - brotli 는 기본 이미지에 모듈이 없어 넣지 않는다.

### 3-3. 프록시 (`stowbase-proxy.conf`)

큰 파일 업로드·다운로드가 지나가는 경로다. 설정 근거는 `StowbaseInstaller/compose/stowbase/template/httpd/README.md` 와 같다.

```nginx
proxy_http_version 1.1;
proxy_set_header Connection "";

# 원래 Host(포트 포함) — SUBDOMAIN 테넌트 판별, 링크·메일 주소, OAuth issuer 가 이 값을 쓴다
proxy_set_header Host $http_host;
proxy_set_header X-Forwarded-Host $http_host;
# 앞단(TLS 종료 L7)이 준 scheme 을 이어받는다. 없으면 nginx 자신의 scheme — map 은 http 블록에:
#   map $http_x_forwarded_proto $stowbase_proto { default $http_x_forwarded_proto; "" $scheme; }
proxy_set_header X-Forwarded-Proto $stowbase_proto;
# 외부 포트 — RemoteIpValve 는 Proto 를 처리하면서 포트를 80/443 으로 바꾼다. 비표준 외부 포트(8443 등)를 지키려면 따로 보낸다.
#   앞단이 준 X-Forwarded-Port → Host 에 적힌 포트 → scheme 기본 포트 순서. map 은 http 블록에:
#   map $http_host $stowbase_host_port { ~:(?<p>\d+)$ $p; default ""; }
#   map "$http_x_forwarded_port|$stowbase_host_port|$stowbase_proto" $stowbase_port {
#       ~^(?<a>\d+)\|   $a;      ~^\|(?<h>\d+)\|  $h;
#       ~\|https$        443;     default           80; }
proxy_set_header X-Forwarded-Port $stowbase_port;
# 클라이언트 IP — nginx 가 최전단이면 받은 XFF 를 버리고 덮어쓴다(위조 방지, 아래)
proxy_set_header X-Forwarded-For $remote_addr;

client_max_body_size 1g;          # 청크 업로드 파트 최대(5TB 파일 ≈ 525MB) + 단일 요청 업로드. 기본 1MB 면 전부 막힌다
proxy_request_buffering off;      # 파트를 nginx 디스크에 모았다 넘기지 않는다
proxy_buffering off;              # 다운로드·MCP 스트리밍을 그대로 흘린다(메모리·디스크에 쌓지 않음)
proxy_read_timeout 300s;          # 큰 파일 complete(파트 조립)
proxy_send_timeout 300s;
client_body_timeout 60s;          # 본문 수신이 멈춘 연결 정리. 읽기 사이 간격만 본다 — Apache mod_reqtimeout 같은 최소 속도는 없다(§4)
```

- **scheme·Host**: 지금 Apache 는 `ProxyPreserveHost On` 만 쓰고 X-Forwarded-Proto·Port 를 직접 넣지 않는다.
  - 그래서 nginx 의 `$scheme`(http)·`$server_port`(80)로 **덮어쓰면 안 된다**.
  - 덮어쓰면 앞단에서 TLS 를 끝내는 배포에서 RemoteIpValve 가 scheme 을 http 로 바꾼다.
  - 그 결과 OAuth issuer(요청 기반)·MCP aud(issuer+`/mcp`)가 맞지 않아 MCP 연결이 실패하고, 공유·메일 링크가 http 가 된다.
  - 호스트 포트를 80 이 아닌 값으로 매핑했다면 포트도 빠진다.
  - RemoteIpValve 는 `X-Forwarded-Proto` 를 처리할 때 포트를 80/443 으로 바꾼다. 그런데 `McpUrls.authority()` 는 `X-Forwarded-Host` 의 포트를 그대로 쓴다. 그래서 외부 포트가 비표준(예: `https://host:8443`)이면 요청 기반 OAuth issuer 와 MCP 메타데이터·aud 가 어긋난다.
  - 그래서 외부 포트를 `X-Forwarded-Port` 로 따로 보낸다. 백엔드는 설정을 더하지 않는다 — Boot 4.2 의 `server.tomcat.remoteip.port-header` 기본값이 `X-Forwarded-Port` 다(2단계 E2E 에서 `Host: …:8443` + `X-Forwarded-Proto: https` 로 issuer·MCP 메타데이터가 `https://…:8443` 인 것 확인). nginx 자신의 `$server_port`(컨테이너 안 80)는 쓰지 않는다.
- **클라이언트 IP(위조 방지)**: 백엔드는 `server.request.header.forwarded.strategy: web-server`(Tomcat RemoteIpValve)다.
  - `internal-proxies` 를 따로 설정하지 않아 기본값인 사설 대역 전체를 신뢰한다.
  - 클라이언트도 사설 IP 를 쓰는 온프레미스에서 XFF 를 덧붙이면(`$proxy_add_x_forwarded_for`), 이렇게 된다.
    1. RemoteIpValve 가 오른쪽부터 풀다가 사설 IP 인 클라이언트 IP 도 프록시로 보고 건너뛴다.
    2. 그래서 클라이언트가 직접 넣은 왼쪽 값을 클라이언트 IP 로 쓴다.
    3. 결과적으로 `IpAccessFilter`·슈퍼관리자 IP 가드를 헤더 하나로 우회할 수 있다.
  - 이 문제는 지금 Apache 에도 있다. 이번에 막는다.
  - nginx 가 최전단이면 `$remote_addr` 로 덮어쓴다.
  - 앞단 LB 가 있으면 nginx `set_real_ip_from <LB 대역>; real_ip_header X-Forwarded-For;` 로 먼저 정리한 뒤 `$remote_addr` 를 넘긴다.
  - 백엔드 `internal-proxies` 는 좁히지 않는다. nginx 가 XFF 를 값 하나(`$remote_addr`)로 덮어쓰면, RemoteIpValve 는 그 값이 사설 IP 여도 더 왼쪽 값이 없으니 그 값을 클라이언트 IP 로 쓴다. 그리고 백엔드 포트는 호스트에 열지 않는다. 2단계 E2E 에서 위조 XFF(203.0.113.66)로 로그인해도 로그인 기록 IP 가 실제 접속 IP 인 것을 확인했다.
- **이어받기**: `Range`·`If-Range` 요청과 `206`·`Content-Range` 응답은 nginx 가 바꾸지 않고 넘긴다(`test/run.sh` 로 확인). `proxy_buffering off` 라서 nginx 가 응답을 다시 만들지도 않는다. 백엔드는 파일·버전 다운로드 링크(`/api/v1/files/download?dt=`·`/api/v1/resources/{seq}/versions/download?dt=`)에서 206 을 준다. 그 밖의 다운로드(`/api/v1/files/{seq}/download` 등)는 항상 전체를 200 으로 준다.
- **우회 경로**: Stowbase compose 는 `stowbase` 의 `8080:8080` 을 호스트에 공개한다. 이 길로 들어오면 위 경로 목록·XFF 정리가 적용되지 않는다. 2단계에서 공개를 없애고 compose 네트워크 안에서만 연다.

## 4. 동작이 바뀌는 곳

| 상황 | 지금 | 옮긴 뒤 |
|---|---|---|
| 없는·비활성 테넌트 `/t/nope/drive/` | 서버가 `/error-page?reason=tenant` 로 302 | 화면 HTML 이 먼저 뜬다. 오류 페이지 이동은 `api` 래퍼(`shared/utils/api.ts` `handleAuthError`)가 TENANT_004 를 받았을 때 한다 |
| 없는 화면 경로 | `/error-page` 로 302 | nginx `404.html` |
| 본문을 아주 느리게 보내는 업로드 연결 | Apache `mod_reqtimeout`(최소 500B/s)이 끊는다 | nginx `client_body_timeout`(읽기 간격 60초)만 있다. 60초 안에 조금씩 보내면 백엔드 연결·업로드 허가를 오래 잡는다. 백엔드 `STOWBASE_TOMCAT_CONNECTION_TIMEOUT`(20초)도 읽기 한 번 기준이라 같다. 운영에서 문제가 되면 nginx 앞 LB·WAF 의 최소 속도나 `limit_conn` 으로 막는다 |

없는 테넌트를 옮긴 뒤 처리하는 흐름은 바로 오류 페이지로 가지 않는 경우가 있다.
- `/api/v1/branding` 은 테넌트 선택 경로(`TENANT_OPTIONAL`)다. 그래서 fallback 이 없는 미등록 슬러그면 TENANT_004 가 아니라 기본 브랜딩(200)을 받는다(비활성 테넌트는 404).
- `config` 는 로그인 전에는 부르지 않는다.
- 그래서 비로그인 진입은 401 → 로그인 화면 → `auth/login-config` 의 TENANT_004 → 오류 페이지 순서로 **한 단계를 더 거친다**.
- `fetch`·axios 를 직접 쓰는 화면(`/oauth2-login` 의 `/oauth2/session` 등)은 이 처리를 타지 않는다.
- → 2단계에서 화면 진입 때 테넌트를 확인하는 가벼운 호출(TENANT_OPTIONAL 이 아닌 공개 API, 예: `auth/login-config`)을 `TenantProvider` 에 둘지 정한다(§8). 두면 지금과 같은 결과(바로 오류 페이지)가 된다.

## 5. 빌드·배포

- **산출물 두 개, 버전 하나.** 같은 커밋에서 `stowbase` 이미지(API jar)와 `stowbase-web` 이미지(nginx + `out/`)를 같은 버전 태그로 만든다. compose 는 두 이미지를 같은 태그로 쓴다.
- `stowbase-web` 이미지는 Stowbase 의 jar 배치와 같은 방식으로 만든다(2단계 구현). `template/nginx/stage-web.sh` 가 `StowbaseFront` 를 빌드(`npm ci && npm run build`)해 `out/` 과 인텔릭트 번들을 `template/nginx/html/` 에 놓고, `Dockerfile` 이 그 폴더를 복사한다. 빌드 컨텍스트가 `template/nginx` 라 저장소 전체를 컨텍스트로 쓰는 멀티 스테이지는 두지 않았다. 3단계에서 jar 가 Node 를 쓰지 않게 되면 Node 는 화면 빌드에만 남는다.
- 인텔릭트(`/intellect/`): 저장소에 소스가 없고, 빌드된 결과가 `template/nginx/intellect` 에 커밋돼 있다(3단계 전에는 jar 의 `static/intellect`). `stage-web.sh` 가 이 폴더를 `html/intellect` 로 복사한다.
- **호환 원칙**: 같은 태그로 함께 배포하는 것이 기본이다. 다만 한쪽만 롤백할 수 있게 API 는 하위 호환으로 바꾼다(필드 추가 → 프론트 반영 → 옛 필드 제거 순서).
- CI:
  - `frontend` 잡이 `out/` 을 만드는 것은 그대로다.
  - `backend` 잡은 API 만 담은 jar 를 만든다(`frontend.skip` 속성은 3단계에서 없앴다).
  - 배포 이미지를 만드는 잡을 둘지는 지금 릴리스 절차(누가 어디서 jar 를 만드는지)를 확인한 뒤 정한다(§8).

## 6. 단계

| 단계 | 내용 | 끝났다는 기준 | 되돌리기 |
|---|---|---|---|
| 1 | 이 문서 | 머지 | — |
| 2 | StowbaseInstaller: `template/nginx`(설정 템플릿·Dockerfile·`stage-web.sh`·설정 검사 `test/run.sh`), compose 의 `httpd` → `nginx`, `stowbase` 포트 공개 제거, 백엔드 경로 목록 검사 테스트(`NginxBackendPathsTest`). 백엔드 설정 변경은 필요 없었다(§3-3). **jar 는 아직 프론트를 포함한다**(화면이 두 곳에 있지만 nginx 만 쓴다) | E2E 통과(§7) | compose 를 `httpd` 로 되돌린다. jar 에 화면이 있어서 바로 동작한다 |
| 3 | `bootJar` 에서 프론트 제거, Gradle node 플러그인 제거, Spring 정적 서빙(`StaticResourceConfig`·`StaticBundleIndex`) 제거. `FrameAncestorsFilter` 는 API 응답용으로 남길지 정한다. 문서·`StowbaseFront/AGENTS.md` 갱신 | jar 에 `static/` 없음, 테스트 통과, E2E 재확인 | 이전 버전 이미지 태그 |

2단계와 3단계를 나누는 이유: 2단계에서 문제가 나면 프록시만 되돌리면 된다. 3단계는 2단계가 운영에서 한동안 돈 뒤에 배포한다.

3단계에서 정한 것
- `FrameAncestorsFilter` 는 남긴다. 백엔드가 직접 내는 응답(미리보기·다운로드·오류)도 iframe 으로 열릴 수 있고, nginx 는 HTML 에만 헤더를 붙인다.
- 백엔드에 없는 경로는 `/api` 밖이어도 `/error-page` 로 보내지 않고 JSON 404 로 답한다. 화면이 없는 백엔드에 직접 접속하면 리다이렉트가 되풀이되기 때문이다. 처리 중 난 오류(OAuth2 authorize 등)는 그대로 nginx 의 `/error-page` 로 보낸다.
- `/t/{slug}` → `/t/{slug}/` 302 와 정적 자산의 테넌트 판별 건너뛰기는 백엔드에서 뺐다. nginx 가 한다.
- **jar 만 띄우는 배포(쿠버네티스 등)는 화면이 사라진다.** 배포 전에 `stowbase-web` 이미지와 같은 라우팅을 먼저 준비한다.

## 7. 확인(2단계 E2E)

| 항목 | 방법 |
|---|---|
| SUBDOMAIN·PATH 두 모드의 화면 이동, 새로고침, 직접 URL 진입 | Playwright. `/t/acme`, `/t/acme/`, `/t/acme/drive/`, 접두 없는 `/drive/` |
| 없는·비활성 테넌트, 없는 화면 경로 | `/t/nope/drive/`(로그인 전·후), `/no-such-page/` |
| 로그인(쿠키), SSO 시작, OAuth2 authorize·consent | 기존 흐름 그대로 |
| MCP 연결 | 동적 등록(`/connect/register`) → authorize → token → `/mcp`. PATH 모드 포함 |
| 브랜딩 이미지 | 화면 로고·파비콘, 비밀번호 재설정 메일 로고(`/branding/images/...`) |
| 앞단 TLS 종료·비표준 포트 | nginx 앞에 TLS 프록시를 두고 issuer·MCP aud·공유 링크가 https 인지. `https://host:8443` 처럼 비표준 외부 포트에서 OAuth issuer 와 MCP 메타데이터의 포트가 같은지 |
| iframe 허용 | `STOWBASE_EMBED_ALLOWED_ORIGINS` 를 비움·`*`·여러 origin(쉼표)으로 두고 nginx 와 백엔드 API 응답의 frame-ancestors 가 같은지, 허용 origin 에서 developers iframe 이 뜨는지 |
| 큰 파일 청크 업로드, 일시정지·재개, complete 300초 근처 | k6 업로드 시나리오(`run-load-test` 스킬) |
| 다운로드 스트리밍·이어받기(Range) | curl `-r`, 브라우저 다운로드 중단 후 재개 |
| 캐시·보안 헤더 | `/_next/static` 은 Cache-Control 하나(immutable), HTML 은 `no-cache` + ETag + frame-ancestors, 재배포 후 새 HTML |
| 클라이언트 IP | IP 제한 정책을 켜고 허용·차단 확인. **위조한 `X-Forwarded-For` 로 차단을 우회할 수 없는지** |
| 우회 경로 | 호스트에서 8080 직접 접근이 막혔는지 |
| 성능 비교 | 다운로드 k6 전후 비교(지금 Apache 대비). 수치는 `observability/k6/results` 에 남긴다 |

### 7-1. 2단계 결과(2026-12-20, 로컬)

실제 백엔드(현재 커밋 jar, 로컬 PostgreSQL·RustFS) 앞에 `template/nginx` 이미지(`stage-web.sh` 로 채운 실제 화면)를 두고 확인했다. 설정 자체는 `test/run.sh`(가짜 백엔드, 53개 검사)로 따로 본다.

| 항목 | 결과 |
|---|---|
| 화면 이동·직접 진입 | 통과 — `/`·`/login/`·`/drive/`·`/t/acme/drive/` 200, `/t/acme` → `/t/acme/` 302, 없는 경로 404(`404.html`), `/intellect/` 200 |
| 로그인(쿠키)·내 드라이브 목록 | 통과(Playwright, 응답 5xx·404 없음) |
| 업로드 | 통과 — 2MB 단일 요청, 40MB 청크 업로드(파트 PUT 이 nginx 통과). 다운로드 내용 SHA-256 일치 |
| MCP 연결 | 통과 — `/connect/register` → `/oauth2/authorize`(→ `/oauth2-login/` → `/oauth2-consent/` 화면, nginx 가 냄) → `/oauth2/token` → `/mcp` initialize 200 |
| 비표준 외부 포트·앞단 TLS | 통과 — `Host: stowbase.example.com:8443` + `X-Forwarded-Proto: https` 에서 AS·PRM 메타데이터가 `https://stowbase.example.com:8443` |
| frame-ancestors | 통과 — 같은 `STOWBASE_EMBED_ALLOWED_ORIGINS` 에서 nginx HTML 과 백엔드 API 응답이 같은 헤더. 쉼표 목록·빈 값·공백은 `test/run.sh` |
| 클라이언트 IP 위조 | 통과 — 위조 XFF 로 로그인해도 로그인 기록 IP 는 실제 접속 IP |
| `stowbase` 재생성 | 통과 — stowbase 없이 nginx 기동(API 502, 화면 200), stowbase 를 다시 만들어 IP 가 바뀐 뒤 재시작 없이 API 401(정상 응답) |
| 응답 헤더 주입 | 통과 — `/t/x%0d%0aX-Injected:%201` 는 404, 헤더 없음 |
| 브랜딩 이미지 경로 | `/branding/images/…` 가 백엔드로 감(백엔드 400 응답). 실제 로고 표시는 확인하지 않음 |
| 이어받기(Range) | nginx 는 그대로 넘김(`test/run.sh`). 백엔드는 파일·버전 다운로드 링크에서 206(§3-3) |
| 우회 경로 | compose 에서 `stowbase` 포트 공개를 없앴다(`expose` 만). Stowbase compose 를 통째로 띄워 확인하지는 않았다 |
| 하지 않음 | PATH·SUBDOMAIN 모드 실제 테넌트(로컬은 dev fallback), SSO, 없는 테넌트 진입(§4), IP 제한 정책 허용·차단, 일시정지·재개·complete 300초, 성능 비교(k6). 설치처 배포 때 확인한다 |

## 8. 정할 것

- 없는 테넌트 진입 처리: `TenantProvider` 에 진입 확인 호출을 둘지(§4).
- `STOWBASE_EMBED_ALLOWED_ORIGINS` 기본값 `*`: 기본 설치를 `'self'` 만으로 좁힐지. developers 를 쓰는 설치처만 origin 을 넣게 하는 방식이다.
- `/swagger-ui`·`/api-docs` 를 운영 nginx 에서 내보낼지.
- ~~인텔릭트(`/intellect/`) 번들의 출처~~ — 정함(2단계): 커밋된 빌드 결과를 `stage-web.sh` 가 복사한다(§5).
- 릴리스 빌드 위치: jar 를 만드는 곳(CI·사내 빌더)에서 `stowbase-web` 이미지도 만들 수 있는지.
- TLS 종료 위치: 지금 Stowbase Apache 는 80 만 연다. 운영에서 TLS 를 어디서 끝내는지(앞단 L7, nginx) 확인한다. nginx 가 끝낸다면 443 설정과 `set_real_ip_from` 이 필요 없는 구성으로 둔다.
