#!/usr/bin/env bash
# PostToolUse(Write): 새 Flyway 마이그레이션을 만들면 jOOQ 재생성을 AI 에게 알린다.
# 막지 않는다(파일은 이미 써졌다). exit 2 의 stderr 가 AI 에게 전달된다.
# 같은 브랜치에서 마이그레이션을 여러 개 만들어도 매번 알린다(이미 생성 코드가 바뀌었는지로 판단하면 두 번째부터 놓친다).
set -u
. "$(dirname "$0")/lib.sh"

file=$(tool_input file_path) || exit 0

case "$file" in
  */StowbaseAPI/src/main/resources/db/migration/V*.sql) ;;
  *) exit 0 ;;
esac

echo "마이그레이션(${file##*/})을 썼습니다. 스키마가 바뀌었다면 'cd StowbaseAPI && ./gradlew jooqCodegen'(Docker 필요)으로 src/main/jooq 를 다시 만들어 같은 커밋에 넣으세요. 이미 했다면 무시하세요." >&2
exit 2
