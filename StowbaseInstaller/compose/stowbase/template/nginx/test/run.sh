#!/usr/bin/env bash
# nginx 설정 검증 — 가짜 백엔드(받은 경로·헤더를 돌려줌)와 테스트용 화면 파일로 라우팅·헤더·리다이렉트·프록시 헤더를 확인한다.
# 실제 백엔드·화면 빌드 없이 설정만 본다. Docker 필요.
#   bash StowbaseInstaller/compose/stowbase/template/nginx/test/run.sh
set -euo pipefail
here=$(cd "$(dirname "$0")/.." && pwd)
tag=stowbase-web-test-$$
net=$tag-net
work=$(mktemp -d)
cleanup() { docker rm -f "$tag-web" "$tag-api" >/dev/null 2>&1 || true; docker network rm "$net" >/dev/null 2>&1 || true; rm -rf "$work"; }
trap cleanup EXIT

# 테스트용 화면 파일
mkdir -p "$work/html"/{drive,oauth2-login,_next/static,intellect/_next/static}
echo 'ROOT'        > "$work/html/index.html"
echo 'STOWBASE'       > "$work/html/drive/index.html"
echo 'OAUTH2LOGIN' > "$work/html/oauth2-login/index.html"
echo 'NOTFOUND'    > "$work/html/404.html"
echo 'ASSET'       > "$work/html/_next/static/a.js"
echo 'IASSET'      > "$work/html/intellect/_next/static/b.js"
echo 'INTELLECT'   > "$work/html/intellect/index.html"
cp -r "$here"/Dockerfile "$here"/conf.d "$here"/stowbase "$here"/15-stowbase-frame-ancestors.sh "$work/"

docker build -q -t "$tag" "$work" >/dev/null
docker network create "$net" >/dev/null
docker run -d --name "$tag-api" --network "$net" --network-alias stowbase \
  -v "$here/test/stub-backend.conf:/etc/nginx/conf.d/default.conf:ro" nginx:1.28-alpine >/dev/null
docker run -d --name "$tag-web" --network "$net" -p 127.0.0.1::80 \
  -e STOWBASE_EMBED_ALLOWED_ORIGINS='https://dev.example.com, https://b.example.com' "$tag" >/dev/null
port=$(docker port "$tag-web" 80/tcp | head -1 | sed 's/.*://')
base="http://127.0.0.1:$port"
for _ in $(seq 1 50); do curl -fs -o /dev/null "$base/" && break; sleep 0.2; done

fail=0; count=0
check() {  # check <설명> <기대 정규식> <curl 인자...>  — 상태줄·헤더·본문을 합친 출력에서 찾는다
  local name=$1 want=$2; shift 2; count=$((count + 1))
  local got; got=$(curl -s -i "$@" 2>&1 | tr -d '\r')
  if ! grep -Eq -- "$want" <<< "$got"; then echo "FAIL $name: /$want/"; sed 's/^/    /' <<< "$got" | head -15; fail=$((fail + 1)); fi
}
nocheck() {  # nocheck <설명> <없어야 할 정규식> <curl 인자...>
  local name=$1 bad=$2; shift 2; count=$((count + 1))
  local got; got=$(curl -s -i "$@" 2>&1 | tr -d '\r')
  if grep -Eq -- "$bad" <<< "$got"; then echo "FAIL $name: /$bad/ 가 있으면 안 됨"; sed 's/^/    /' <<< "$got" | head -15; fail=$((fail + 1)); fi
}

# ── 백엔드 경로(접두 없음·PATH 테넌트) ──
for p in /api/v1/files /t/acme/api/v1/files /api/public/v1/x /mcp /t/acme/mcp /oauth2/authorize /oauth2/session \
         /connect/register /t/acme/connect/register /.well-known/openid-configuration \
         /.well-known/oauth-authorization-server/t/acme /t/acme/.well-known/oauth-protected-resource/mcp \
         /branding/images/logo /t/acme/branding/images/favicon; do
  check "백엔드 $p" "backend uri=$p( |\$)" "$base$p"
done
# ── 백엔드가 아닌 것 ──
check "화면 /oauth2-login/"      'OAUTH2LOGIN'        "$base/oauth2-login/"
check "/api-docs 는 프록시 안 함" '^HTTP/1.1 404'     "$base/api-docs"
check "/swagger-ui/ 프록시 안 함" '^HTTP/1.1 404'     "$base/swagger-ui/index.html"
check "/apix 는 화면 규칙"        'NOTFOUND'           "$base/apix"
# ── 화면 ──
check "/ → index"                 'ROOT'               "$base/"
check "/drive → drive/index.html" '^HTTP/1.1 200'      "$base/drive"
check "/drive/ 본문"              'STOWBASE'              "$base/drive/"
check "PATH 테넌트 /t/acme 302"   '^Location: /t/acme/$' "$base/t/acme"
check "PATH 302 쿼리 유지"        '^Location: /t/acme/\?x=1$' "$base/t/acme?x=1"
check "PATH 테넌트 루트"          'ROOT'               "$base/t/acme/"
check "PATH 테넌트 화면"          'STOWBASE'              "$base/t/acme/drive/"
check "PATH 테넌트 확장자 없음"   'STOWBASE'              "$base/t/acme/drive"
check "없는 화면 → 404.html"      'NOTFOUND'           "$base/no-such-page/"
check "없는 화면 상태 404"        '^HTTP/1.1 404'      "$base/no-such-page/"
# ── 슬러그 문자 집합(백엔드 서브도메인 규칙) — CR·LF 가 302 Location 으로 새지 않는다 ──
nocheck "302 헤더 주입(CRLF) 없음" '^X-Injected:'      "$base/t/x%0d%0aX-Injected:%201"
check "CRLF 슬러그는 302 안 함"   '^HTTP/1.1 404'      "$base/t/x%0d%0aX-Injected:%201"
check "점이 든 슬러그 302"        '^Location: /t/a.b-1/$' "$base/t/a.b-1"
check "대문자 슬러그는 백엔드 아님" '^HTTP/1.1 404'    "$base/t/ACME/api/v1/files"
# ── 캐시·보안 헤더 ──
check "HTML no-cache"             '^Cache-Control: no-cache$' "$base/drive/"
check "HTML ETag"                 '^ETag: '            "$base/drive/"
check "HTML nosniff"              '^X-Content-Type-Options: nosniff$' "$base/drive/"
check "HTML frame-ancestors(쉼표 → 공백)" "^Content-Security-Policy: frame-ancestors 'self' https://dev.example.com https://b.example.com\$" "$base/drive/"
check "PATH 화면 frame-ancestors" "^Content-Security-Policy: frame-ancestors 'self'" "$base/t/acme/drive/"
check "404 화면 frame-ancestors"  "^Content-Security-Policy: frame-ancestors 'self'" "$base/no-such-page/"
check "자산 immutable"            '^Cache-Control: public, max-age=31536000, immutable$' "$base/_next/static/a.js"
check "인텔릭트 자산 immutable"   '^Cache-Control: public, max-age=31536000, immutable$' "$base/intellect/_next/static/b.js"
count=$((count + 1)); n=$(curl -s -i "$base/_next/static/a.js" | grep -ci '^cache-control:'); [ "$n" = 1 ] || { echo "FAIL 자산 Cache-Control 헤더가 $n 개"; fail=$((fail + 1)); }
nocheck "백엔드 응답에 HTML 헤더 없음" '^Cache-Control: no-cache' "$base/api/v1/files"
nocheck "server_tokens off"       '^Server: nginx/'    "$base/"
# ── 프록시 헤더 ──
check "Host 보존"                 'host=stowbase.example.com xfh=stowbase.example.com ' -H 'Host: stowbase.example.com' "$base/api/v1/x"
check "Host 포트 보존·외부 포트"  'host=stowbase.example.com:8443 .* port=8443 ' -H 'Host: stowbase.example.com:8443' "$base/api/v1/x"
check "앞단 https, 포트 없음 → 443" 'proto=https port=443 ' -H 'Host: stowbase.example.com' -H 'X-Forwarded-Proto: https' "$base/api/v1/x"
check "앞단 포트 우선"            'proto=https port=9443 ' -H 'X-Forwarded-Proto: https' -H 'X-Forwarded-Port: 9443' "$base/api/v1/x"
check "앞단 없음 → http, 80"      'proto=http port=80 ' -H 'Host: stowbase.example.com' "$base/api/v1/x"
check "XFF 위조 무시"             'xff=[0-9.]+ range' -H 'X-Forwarded-For: 1.2.3.4' "$base/api/v1/x"
nocheck "XFF 위조 값 전달 안 함"  'xff=.*1\.2\.3\.4' -H 'X-Forwarded-For: 1.2.3.4' "$base/api/v1/x"
check "Range 전달"                'range=bytes=100-199' -H 'Range: bytes=100-199' "$base/api/v1/files/1/download"
# ── 접근 로그 — 토큰이 남지 않는다 ──
curl -s -o /dev/null -H "Referer: $base/s/?t=SECRET1" "$base/api/v1/files/download?dt=SECRET2&ss=1"
curl -s -o /dev/null "$base/t/acme/login/?redirect=%2Fs%2F%3Ft%3DSECRET3"
curl -s -o /dev/null "$base/api/v1/shares/link/SECRET4?x=1"
curl -s -o /dev/null "$base/drive/"
log=$(docker logs "$tag-web" 2>/dev/null)
for want in '"GET /api/v1/files/download\?\*\*\* HTTP/1.1" 200 [0-9]+ "http://[^"?]*/s/\?\*\*\*"' '"GET /t/acme/login/\?\*\*\* ' \
            '"GET /api/v1/shares/link/\*\*\* ' '"GET /drive/ HTTP/1.1" 200 '; do
  count=$((count + 1)); grep -Eq -- "$want" <<< "$log" || { echo "FAIL 접근 로그: /$want/"; fail=$((fail + 1)); }
done
count=$((count + 1)); if grep -q SECRET <<< "$log"; then echo 'FAIL 접근 로그에 토큰이 남음'; grep SECRET <<< "$log"; fail=$((fail + 1)); fi
# ── 큰 본문(청크 파트 20MB) 통과 ──
count=$((count + 1)); code=$(head -c 20971520 /dev/zero | curl -s -o /dev/null -w '%{http_code}' -X PUT --data-binary @- "$base/api/v1/uploads/1/parts/1")
[ "$code" = 200 ] || { echo "FAIL 20MB PUT: $code"; fail=$((fail + 1)); }
# ── 백엔드가 응답하지 못할 때 — 오류 로그에도 토큰이 남지 않고, 원인은 접근 로그에 남는다 ──
check "백엔드가 끊음 → 502"       '^HTTP/1.1 502'      -H "Referer: $base/s/?t=SECRET5" "$base/api/v1/dropped?dt=SECRET6"
log=$(docker logs "$tag-web" 2>&1)
count=$((count + 1)); grep -Eq '/dropped\?\*\*\* HTTP/1.1" 502 .* upstream="[^"]+" upstream_status="(502, )?502" upstream_time="[0-9., ]+/[-, ]+/[0-9., ]+" upstream_bytes="(0, )?0/-"' <<< "$log" || { echo 'FAIL 502 원인이 접근 로그에 없음'; fail=$((fail + 1)); }
count=$((count + 1)); if grep -q SECRET <<< "$log"; then echo 'FAIL 백엔드가 응답하지 못할 때 토큰이 남음'; grep SECRET <<< "$log"; fail=$((fail + 1)); fi

# ── frame-ancestors 스크립트(백엔드 EmbedProperty·FrameAncestorsFilter 와 같은 결과) ──
fa() { docker run --rm --entrypoint sh "${@:2}" -e STOWBASE_FRAME_ANCESTORS_CONF=/tmp/fa "$tag" -c '/docker-entrypoint.d/15-stowbase-frame-ancestors.sh >/dev/null && cat /tmp/fa' | sed 's/.*Policy "\(.*\)" always;/\1/'; }
expect_fa() { count=$((count + 1)); local got; got=$(fa "$@"); [ "$got" = "$1" ] || { echo "FAIL frame-ancestors ${*:2}: '$got' (기대 '$1')"; fail=$((fail + 1)); }; }
expect_fa "frame-ancestors 'self' *"                                     # 변수 없음 → 백엔드 기본값 * 와 같게
expect_fa "frame-ancestors 'self'"                       -e STOWBASE_EMBED_ALLOWED_ORIGINS=
expect_fa "frame-ancestors 'self'"                       -e 'STOWBASE_EMBED_ALLOWED_ORIGINS= , ,'
expect_fa "frame-ancestors 'self' https://a.com"         -e STOWBASE_EMBED_ALLOWED_ORIGINS=https://a.com
expect_fa "frame-ancestors 'self' https://a.com https://b.com" -e 'STOWBASE_EMBED_ALLOWED_ORIGINS= https://a.com ,,https://b.com '
expect_fa "frame-ancestors 'self' https://*.a.com:8443 'none'" -e "STOWBASE_EMBED_ALLOWED_ORIGINS=https://*.a.com:8443,'none'"
# 설정 문자열을 깨거나 지시어를 끼워 넣을 수 있는 값은 거절 — 컨테이너가 뜨지 않는다
for bad in 'https://a.com" always; return 200 "x' 'https://a.com;x' 'https://$host'; do
  count=$((count + 1))
  if docker run --rm -e "STOWBASE_EMBED_ALLOWED_ORIGINS=$bad" "$tag" nginx -t >/dev/null 2>&1; then echo "FAIL 잘못된 origin 을 받아들임: $bad"; fail=$((fail + 1)); fi
done

echo "nginx 설정 테스트: $((count - fail))/$count 통과"
[ $fail -eq 0 ]
