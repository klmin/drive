#!/usr/bin/env bash
# PostToolUse(Write): 새 Flyway 마이그레이션을 만들었는데 jOOQ 생성 코드가 아직 그대로면 AI 에게 재생성을 알린다.
# 막지 않는다(파일은 이미 써졌다). exit 2 의 stderr 가 AI 에게 전달된다.
set -u

file=$(python3 -c 'import json,sys; print(json.load(sys.stdin).get("tool_input",{}).get("file_path",""))')

case "$file" in
  */DriveAPI/src/main/resources/db/migration/V*.sql) ;;
  *) exit 0 ;;
esac

root=$(git -C "$(dirname "$file")" rev-parse --show-toplevel 2>/dev/null) || exit 0
if [ -z "$(git -C "$root" status --porcelain -- DriveAPI/src/main/jooq)" ] \
   && git -C "$root" diff --quiet origin/main -- DriveAPI/src/main/jooq 2>/dev/null; then
  echo "마이그레이션을 추가했습니다. 스키마가 바뀌었다면 'cd DriveAPI && ./gradlew jooqCodegen'(Docker 필요)으로 src/main/jooq 를 다시 만들어 같은 커밋에 넣으세요." >&2
  exit 2
fi
exit 0
