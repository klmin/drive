#!/usr/bin/env bash
# PreToolUse(Edit|Write): AI 가 직접 고치면 안 되는 파일을 막는다(exit 2, 사유는 stderr 로 AI 에게 전달).
#   1) main 에 이미 있는 Flyway 마이그레이션 — 운영 DB 에 적용됐을 수 있어 고치면 체크섬이 어긋나 기동이 실패한다.
#      새로 만드는 V 파일, 내 브랜치에서 만든(아직 main 에 없는) V 파일은 통과.
#      main ref 를 찾지 못하면 판단할 수 없으므로 막는다(git fetch origin main 후 다시).
#      꼭 고쳐야 하면 STOWBASE_ALLOW_MIGRATION_EDIT=1 (settings.local.json 의 env) 로 잠시 허용한다. 적용된 DB 는 flyway repair 필요.
#   2) jOOQ 생성 코드(StowbaseAPI/src/main/jooq) — ./gradlew jooqCodegen 으로만 만든다.
#   3) OpenAPI 문서(docs/openapi/*.json) — ./gradlew openapiExport 로만 만든다.
#   4) 프론트 API 생성 타입(StowbaseFront/types/*.gen.ts) — npm run api:types 로만 만든다.
# 한계: Bash(sed -i, 리다이렉트 등)로 고치는 것은 이 훅에 걸리지 않는다. AGENTS.md 지침과 리뷰·CI 로 막는다.
set -u
. "$(dirname "$0")/lib.sh"

file=$(tool_input file_path) || fail_closed
block() { echo "$1" >&2; exit 2; }

case "$file" in
  */StowbaseAPI/src/main/resources/db/migration/V*.sql)
    [ "${STOWBASE_ALLOW_MIGRATION_EDIT:-}" = "1" ] && exit 0
    root=$(git -C "$(dirname "$file")" rev-parse --show-toplevel 2>/dev/null) || exit 0
    rel=$(repo_rel "$file") || exit 0
    ref=$(main_ref "$root") || block "main 브랜치 기준을 찾지 못해 마이그레이션 수정 여부를 판단할 수 없습니다. 'git fetch origin main' 후 다시 시도하세요."
    # 백엔드 폴더 이름이 바뀌어도 찾게 파일 이름으로 본다(guard-bash 와 같다)
    if git -C "$root" ls-tree -r --name-only "$ref" | grep -qF "/src/main/resources/db/migration/${file##*/}"; then
      block "main 에 이미 있는 마이그레이션($rel)입니다. 수정하지 말고 새 V 파일을 만드세요(.claude/skills/add-migration). 사람이 꼭 고쳐야 한다고 하면 STOWBASE_ALLOW_MIGRATION_EDIT=1 로 허용하도록 안내하세요."
    fi ;;
  */StowbaseAPI/src/main/jooq/*)
    block "jOOQ 생성 코드는 직접 고치지 않습니다. 마이그레이션을 고친 뒤 'cd StowbaseAPI && ./gradlew jooqCodegen' 으로 다시 만드세요." ;;
  */docs/openapi/*.json)
    block "OpenAPI 문서는 직접 고치지 않습니다. 컨트롤러를 고친 뒤 'cd StowbaseAPI && ./gradlew openapiExport' 로 다시 만드세요." ;;
  */StowbaseFront/types/*.gen.ts)
    block "프론트 API 생성 타입은 직접 고치지 않습니다. docs/openapi 를 다시 내보낸 뒤 'cd StowbaseFront && npm run api:types' 로 다시 만드세요." ;;
esac
exit 0
