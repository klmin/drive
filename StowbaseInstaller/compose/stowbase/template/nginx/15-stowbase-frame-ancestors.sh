#!/bin/sh
# STOWBASE_EMBED_ALLOWED_ORIGINS(쉼표 구분, 백엔드 embed.allowed-origins 와 같은 변수) → CSP frame-ancestors 헤더 설정 파일.
# 백엔드 FrameAncestorsFilter·EmbedProperty 와 같은 결과: 항목 앞뒤 공백 제거, 빈 항목 제외, 공백으로 이어 붙임, 비면 'self' 만.
# CSP 에서 쉼표는 정책 구분자라 그대로 넣으면 허용한 origin 도 막힌다.
# 값은 nginx 설정 문자열에 들어가므로 CSP 소스 표현에 쓰는 문자(영숫자 * : / . _ - ' [ ])만 받는다 — 따옴표·; ·$ 가 섞이면
# 설정이 깨지거나 지시어가 끼어든다. 어긋난 항목이 있으면 그 항목을 알리고 실패한다(컨테이너가 뜨지 않는다).
set -euf   # -f: 항목의 * 를 파일 이름으로 펼치지 않는다
out=${STOWBASE_FRAME_ANCESTORS_CONF:-/etc/nginx/stowbase/frame-ancestors.conf}
origins=""
for item in $(printf '%s' "${STOWBASE_EMBED_ALLOWED_ORIGINS-*}" | tr ',' '\n' | sed 's/^[[:space:]]*//; s/[[:space:]]*$//'); do
    if printf '%s' "$item" | grep -q "[^]A-Za-z0-9*:/._'[-]"; then   # busybox ash 의 case 대괄호는 ] 이스케이프가 달라 grep 으로 본다
        echo "15-stowbase-frame-ancestors: STOWBASE_EMBED_ALLOWED_ORIGINS 에 쓸 수 없는 항목: $item" >&2
        exit 1
    fi
    origins="${origins:+$origins }$item"
done
policy="frame-ancestors 'self'${origins:+ $origins}"
printf 'add_header Content-Security-Policy "%s" always;\n' "$policy" > "$out"
echo "15-stowbase-frame-ancestors: $policy"
