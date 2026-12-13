#!/usr/bin/env bash
# PostToolUse(Edit|Write): 고친 프론트 파일 하나만 Prettier 로 포맷한다(DriveFront/prettier.config.mjs).
# 1초 안팎이라 훅에 둔다. node_modules 가 없으면(설치 전) 조용히 건너뛴다. 포맷 실패로 작업을 막지 않는다.
set -u

file=$(python3 -c 'import json,sys; print(json.load(sys.stdin).get("tool_input",{}).get("file_path",""))')

case "$file" in
  */DriveFront/node_modules/*) exit 0 ;;
  */DriveFront/*.js|*/DriveFront/*.jsx|*/DriveFront/*.mjs|*/DriveFront/*.cjs|*/DriveFront/*.css|*/DriveFront/*.scss) ;;
  *) exit 0 ;;
esac

front=${file%%/DriveFront/*}/DriveFront
prettier="$front/node_modules/.bin/prettier"
[ -x "$prettier" ] || exit 0

(cd "$front" && "$prettier" --write --log-level warn "$file") >&2 || true
exit 0
