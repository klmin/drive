#!/usr/bin/env bash
# PostToolUse(Edit|Write): 고친 파일 하나만 포맷한다. 포맷 실패로 작업을 막지 않는다.
#   DriveFront(js·jsx·mjs·cjs·css·scss) → Prettier(DriveFront/prettier.config.mjs). node_modules 가 없으면 건너뜀
#   DriveAPI(java)                      → Spotless(palantir-java-format). Gradle 데몬이 떠 있으면 1~2초, 처음 한 번은 느리다
set -u

file=$(python3 -c 'import json,sys; print(json.load(sys.stdin).get("tool_input",{}).get("file_path",""))')

case "$file" in
  */node_modules/*|*/DriveAPI/src/main/jooq/*) exit 0 ;;
  */DriveFront/*.js|*/DriveFront/*.jsx|*/DriveFront/*.mjs|*/DriveFront/*.cjs|*/DriveFront/*.css|*/DriveFront/*.scss)
    front=${file%%/DriveFront/*}/DriveFront
    [ -x "$front/node_modules/.bin/prettier" ] || exit 0
    (cd "$front" && node_modules/.bin/prettier --write --log-level warn "$file") >&2 || true ;;
  */DriveAPI/src/*.java)
    api=${file%%/DriveAPI/*}/DriveAPI
    (cd "$api" && ./gradlew -q spotlessApply -Pfrontend.skip=true -PspotlessIdeHook="$file") >/dev/null 2>&1 || true ;;
esac
exit 0
