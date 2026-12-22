#!/usr/bin/env bash
# 웹 화면 번들을 html/ 에 놓는다 — `docker compose build nginx` 전에 실행한다(jar 를 template/drive/data/service 에 두는 것과 같은 자리).
#   - DriveFront 정적 빌드(vite build → out/)
#   - 인텔릭트 번들(/intellect/) — 소스가 저장소에 없고 빌드된 결과만 DriveAPI/src/main/resources/static/intellect 에 있다
# 사용: ./stage-web.sh            DriveFront 를 npm ci·build 한 뒤 복사
#       ./stage-web.sh --no-build  이미 만든 DriveFront/out 을 복사
set -euo pipefail

here="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
repo="$(cd "$here/../../../../.." && pwd)"
front="$repo/DriveFront"
intellect="$repo/DriveAPI/src/main/resources/static/intellect"
html="$here/html"

if [ "${1:-}" != --no-build ]; then
    (cd "$front" && npm ci && npm run build)
fi
for required in "$front/out/index.html" "$front/out/404.html" "$intellect/index.html"; do
    [ -f "$required" ] || { echo "[ERROR] 없음: $required" >&2; exit 1; }
done

find "$html" -mindepth 1 ! -name .gitkeep -delete
cp -R "$front/out/." "$html/"
cp -R "$intellect" "$html/intellect"
echo "[OK] $html ← DriveFront/out + intellect"
