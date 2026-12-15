#!/usr/bin/env bash
# 훅 판정 테스트 — 막아야 할 입력은 막고(exit 2), 통과해야 할 입력은 통과(exit 0)하는지 본다.
# 보안 장치라 파싱이 깨지거나 훅 입력 형식이 바뀌면 조용히 통과시킬 수 있어서 둔다. CI 가 .claude/hooks 변경 시 돌린다.
#   bash .claude/hooks/test-hooks.sh
set -u
dir=$(cd "$(dirname "$0")" && pwd)
root=$(git -C "$dir" rev-parse --show-toplevel)
fail=0; count=0

# run <훅> <tool_input JSON> → 종료 코드(ask 는 "ask")
run() {
  local out code
  out=$(jq -nc --argjson ti "$2" --arg cwd "$root" '{tool_input: $ti, cwd: $cwd}' | "$dir/$1" 2>/dev/null); code=$?
  [ $code -eq 0 ] && grep -q '"permissionDecision":"ask"' <<< "$out" && { echo ask; return; }
  echo $code
}
expect() {  # expect <기대: 0|2|ask> <훅> <tool_input JSON>
  count=$((count + 1))
  local got; got=$(run "$2" "$3")
  if [ "$got" != "$1" ]; then
    echo "FAIL [$2] 기대 $1, 실제 $got: $3"; fail=$((fail + 1))
  fi
}
bash_cmd() { jq -nc --arg c "$1" '{command: $c}'; }
file() { jq -nc --arg f "$root/$1" '{file_path: $f}'; }

# 기존 마이그레이션(main 에 있는 파일) 하나
migration=$(git -C "$root" ls-tree --name-only origin/main DriveAPI/src/main/resources/db/migration/ 2>/dev/null | grep '/V[^/]*\.sql$' | head -1)

# ── guard-bash: 강제 push ──
for c in "git push --force" "git push -f origin x" "git push origin main --force" "git push -uf origin x" \
         "git push origin +main" "cd x && git push -f"; do
  expect 2 guard-bash.sh "$(bash_cmd "$c")"
done
for c in "git push -u origin x" "git push --force-with-lease origin x" "git status"; do
  expect 0 guard-bash.sh "$(bash_cmd "$c")"
done

# ── guard-bash: .env 읽기 ──
for c in "cat .env" "cat DriveAPI/.env.local" "grep KEY .env" "source .env" ". ./.env" "head -1 .env.prod" \
         "x=\$(cat .env)" "cat < .env" "while read l; do echo \$l; done < .env" "cp .env /tmp/x" "sudo cat .env"; do
  expect 2 guard-bash.sh "$(bash_cmd "$c")"
done
for c in "cat .env.example" "cp .env.example .env" "ls -a" "grep -n KEY .env.example" "echo .env"; do
  expect 0 guard-bash.sh "$(bash_cmd "$c")"
done

# ── guard-bash: 보호 파일 쓰기 ──
for c in "sed -i s/a/b/ DriveAPI/src/main/jooq/com/x/Tables.java" "echo x > docs/openapi/drive-api.json" \
         "echo x >> docs/openapi/drive-api.json" "cat a | tee DriveAPI/src/main/jooq/X.java" \
         "cp /tmp/a.json docs/openapi/drive-public-api.json" "rm DriveAPI/src/main/jooq/X.java" \
         "perl -pi -e s/a/b/ docs/openapi/drive-api.json"; do
  expect 2 guard-bash.sh "$(bash_cmd "$c")"
done
[ -n "$migration" ] && expect 2 guard-bash.sh "$(bash_cmd "sed -i s/a/b/ $migration")"
for c in "echo x > DriveAPI/src/main/resources/db/migration/V9999__new.sql" "cat docs/openapi/drive-api.json" \
         "sed -n 1p DriveAPI/src/main/jooq/X.java" "cd DriveAPI && ./gradlew jooqCodegen" "git checkout -- docs/openapi/drive-api.json"; do
  expect 0 guard-bash.sh "$(bash_cmd "$c")"
done

# ── guard-bash: 분해 우회(리뷰 사례) — 줄바꿈·따옴표 안 명령 치환·앞의 rm -rf·cd 뒤 상대 경로 ──
nl=$'\n'
for c in "cd DriveAPI${nl}cat .env" "git status${nl}git push -f origin main" "ls${nl}sed -i s/a/b/ DriveAPI/src/main/jooq/X.java" \
         'x="$(cat .env)"' 'echo "$(cat .env)"' 'echo "`cat .env`"' "diff <(cat .env) .env.example" \
         "rm -rf build && cat .env" "rm -rf build; sed -i s/a/b/ DriveAPI/src/main/jooq/X.java" "(cat .env)" \
         "true;(cat .env)" "true&&(cat .env)" "cat <<EOF${nl}\$(cat .env)${nl}EOF" "cat <<EOF${nl}\`cat .env\`${nl}EOF" \
         "cat <<< hello${nl}cat .env" "< .env cat" "<.env cat" "mv docs/openapi/drive-api.json /tmp/x.json" \
         "mv DriveAPI/src/main/jooq/X.java /tmp/" "echo \"<<EOF\"${nl}cat .env" "if true; then cat .env; fi" \
         "for f in a; do cat .env; done" "while true; do grep K .env; done" "{ cat .env; }" "! cat .env" \
         "cp /tmp/drive-api.json docs/openapi/" "cp /tmp/Tables.java DriveAPI/src/main/jooq/com/thinkfree/drive/jooq/"; do
  expect 2 guard-bash.sh "$(bash_cmd "$c")"
done
expect ask guard-bash.sh "$(bash_cmd "ls${nl}rm -rf build")"
[ -n "$migration" ] && expect 2 guard-bash.sh "$(bash_cmd "cd DriveAPI && sed -i s/x/y/ src/main/resources/db/migration/${migration##*/}")"
# 정상 작업은 막지 않는다 — .env 로 쓰기, heredoc 본문의 .env 언급
for c in "cat .env.example > .env" "grep -v X .env.example > .env.local" \
         "cat > ENV_VARIABLES.md <<'EOF'${nl}.env.local 에 값을 넣는다${nl}cat .env${nl}EOF" \
         "cat <<'EOF'${nl}\$(cat .env)${nl}EOF" \
         "git commit -m \"\$(cat <<'EOF'${nl}fix .env docs${nl}EOF${nl})\""; do
  expect 0 guard-bash.sh "$(bash_cmd "$c")"
done

# ── guard-bash: rm -rf 는 확인 ──
for c in "rm -rf build" "rm -fr build" "rm -r -f build" "rm --recursive --force build"; do
  expect ask guard-bash.sh "$(bash_cmd "$c")"
done
expect 0 guard-bash.sh "$(bash_cmd "rm a.txt")"

# ── guard-files: Edit·Write 대상 ──
expect 2 guard-files.sh "$(file DriveAPI/src/main/jooq/com/thinkfree/drive/jooq/Tables.java)"
expect 2 guard-files.sh "$(file docs/openapi/drive-api.json)"
[ -n "$migration" ] && expect 2 guard-files.sh "$(file "$migration")"
expect 0 guard-files.sh "$(file DriveAPI/src/main/resources/db/migration/V9999__new.sql)"
expect 0 guard-files.sh "$(file DriveAPI/src/main/java/com/thinkfree/drive/X.java)"

# ── guard-secrets: Read·Grep ──
expect 2 guard-secrets.sh "$(file .env)"
expect 2 guard-secrets.sh "$(file DriveInstaller/.env.prod)"
expect 2 guard-secrets.sh '{"pattern":"KEY","glob":"**/.env*"}'
expect 0 guard-secrets.sh "$(file .env.example)"
expect 0 guard-secrets.sh '{"pattern":"KEY","glob":"**/.env.example"}'

[ -z "$migration" ] && echo "경고: origin/main 의 마이그레이션을 찾지 못해 기존 마이그레이션 사례를 건너뜀('git fetch origin main')"
echo "훅 테스트: $((count - fail))/$count 통과"
[ $fail -eq 0 ]
