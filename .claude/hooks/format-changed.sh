#!/usr/bin/env bash
# PostToolUse(Edit|Write): 고친 파일 하나만 포맷한다. 포맷 실패로 작업을 막지 않는다(실패하면 stderr 에 한 줄 남김).
#   StowbaseFront(js·jsx·ts·tsx·mjs·cjs·css·scss) → Prettier(StowbaseFront/prettier.config.mjs). node_modules 가 없으면 건너뜀
#   StowbaseAPI(java)                      → Spotless(palantir-java-format). Gradle 데몬이 떠 있으면 1~2초, 처음 한 번은 느리다
#                                         Spotless 는 main 대비 바뀐 파일만 다루므로 main ref 가 없으면 건너뛴다
set -u
. "$(dirname "$0")/lib.sh"

file=$(tool_input file_path) || exit 0

case "$file" in
  */node_modules/*|*/StowbaseAPI/src/main/jooq/*) exit 0 ;;
  */StowbaseFront/*.js|*/StowbaseFront/*.jsx|*/StowbaseFront/*.ts|*/StowbaseFront/*.tsx|*/StowbaseFront/*.mjs|*/StowbaseFront/*.cjs|*/StowbaseFront/*.css|*/StowbaseFront/*.scss)
    front=${file%%/StowbaseFront/*}/StowbaseFront
    [ -x "$front/node_modules/.bin/prettier" ] || exit 0
    (cd "$front" && node_modules/.bin/prettier --write --log-level warn "$file") >&2 \
      || echo "[format] Prettier 실패: ${file##*/} (작업은 계속한다)" >&2 ;;
  */StowbaseAPI/src/*.java)
    api=${file%%/StowbaseAPI/*}/StowbaseAPI
    if ! git -C "$api" rev-parse --verify -q origin/main >/dev/null; then
      echo "[format] origin/main 이 없어 Java 포맷을 건너뜀. 'git fetch origin main' 후 './gradlew spotlessApply'" >&2
      exit 0
    fi
    (cd "$api" && ./gradlew -q spotlessApply -PspotlessIdeHook="$file") >/dev/null 2>&1 \
      || echo "[format] Spotless 실패: ${file##*/}. 'cd StowbaseAPI && ./gradlew spotlessApply' 로 확인" >&2 ;;
esac
exit 0
