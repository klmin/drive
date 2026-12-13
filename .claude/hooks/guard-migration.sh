#!/usr/bin/env bash
# PreToolUse(Edit|Write): main 에 이미 들어간 Flyway 마이그레이션 수정을 막는다.
# 운영 DB 에 적용됐을 수 있어 고치면 체크섬이 어긋나 기동이 실패한다.
# 내 브랜치에서 새로 만든(아직 main 에 없는) V 파일은 고쳐도 된다.
set -u

file=$(python3 -c 'import json,sys; print(json.load(sys.stdin).get("tool_input",{}).get("file_path",""))')

case "$file" in
  */DriveAPI/src/main/resources/db/migration/V*.sql) ;;
  *) exit 0 ;;
esac

root=$(git -C "$(dirname "$file")" rev-parse --show-toplevel 2>/dev/null) || exit 0
rel=${file#"$root"/}

if git -C "$root" cat-file -e "origin/main:$rel" 2>/dev/null; then
  echo "main 에 이미 있는 마이그레이션($rel)입니다. 수정하지 말고 새 V 파일을 만드세요 (.claude/skills/add-migration 참고)." >&2
  exit 2
fi
exit 0
