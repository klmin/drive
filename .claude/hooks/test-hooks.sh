#!/usr/bin/env bash
# 훅 판정 테스트 — 막아야 할 입력은 막고(exit 2), 통과해야 할 입력은 통과(exit 0)하는지 본다.
# 보안 장치라 파싱이 깨지거나 훅 입력 형식이 바뀌면 조용히 통과시킬 수 있어서 둔다. CI 가 .claude/hooks·.githooks 변경 시 돌린다.
#   bash .claude/hooks/test-hooks.sh
set -u
dir=$(cd "$(dirname "$0")" && pwd)
root=$(git -C "$dir" rev-parse --show-toplevel)
fail=0; count=0

# run <훅> <tool_input JSON> → 종료 코드(ask 는 "ask"). 훅 입력의 cwd 는 $in_dir(기본: 저장소 루트)
run() {
  local out code
  out=$(jq -nc --argjson ti "$2" --arg cwd "${in_dir:-$root}" '{tool_input: $ti, cwd: $cwd}' | "$dir/$1" 2>/dev/null); code=$?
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
migration=$(git -C "$root" ls-tree -r --name-only origin/main 2>/dev/null | grep '/src/main/resources/db/migration/V[^/]*\.sql$' | head -1)

# ── guard-bash: 강제 push ──
for c in "git push --force" "git push -f origin x" "git push origin main --force" "git push -uf origin x" \
         "git push origin +main" "cd x && git push -f"; do
  expect 2 guard-bash.sh "$(bash_cmd "$c")"
done
for c in "git push -u origin x" "git push --force-with-lease origin x" "git status"; do
  expect 0 guard-bash.sh "$(bash_cmd "$c")"
done

# ── guard-bash: .env 읽기 ──
for c in "cat .env" "cat StowbaseAPI/.env.local" "grep KEY .env" "source .env" ". ./.env" "head -1 .env.prod" \
         "x=\$(cat .env)" "cat < .env" "while read l; do echo \$l; done < .env" "cp .env /tmp/x" "sudo cat .env"; do
  expect 2 guard-bash.sh "$(bash_cmd "$c")"
done
for c in "cat .env.example" "cp .env.example .env" "ls -a" "grep -n KEY .env.example" "echo .env"; do
  expect 0 guard-bash.sh "$(bash_cmd "$c")"
done

# ── guard-bash: 보호 파일 쓰기 ──
for c in "sed -i s/a/b/ StowbaseAPI/src/main/jooq/com/x/Tables.java" "echo x > docs/openapi/stowbase-api.json" \
         "echo x >> docs/openapi/stowbase-api.json" "cat a | tee StowbaseAPI/src/main/jooq/X.java" \
         "cp /tmp/a.json docs/openapi/stowbase-public-api.json" "rm StowbaseAPI/src/main/jooq/X.java" \
         "perl -pi -e s/a/b/ docs/openapi/stowbase-api.json"; do
  expect 2 guard-bash.sh "$(bash_cmd "$c")"
done
# 프론트 API 생성 타입 — 생성 파일은 막고, 같은 폴더의 손으로 쓴 파일(api.ts)과 생성 명령은 통과
for c in "sed -i s/a/b/ StowbaseFront/types/api.gen.ts" "echo x > StowbaseFront/types/public-api.gen.ts" \
         "cd StowbaseFront/types && echo x > api.gen.ts" "rm -r StowbaseFront/types" "mv StowbaseFront/types /tmp/t" \
         "cp /tmp/x.ts StowbaseFront/types/api.gen.ts" "find StowbaseFront -name '*.gen.ts' -delete"; do
  expect 2 guard-bash.sh "$(bash_cmd "$c")"
done
for c in "cd StowbaseFront && npm run api:types" "cat StowbaseFront/types/api.gen.ts" "sed -i s/a/b/ StowbaseFront/types/api.ts" \
         "git checkout -- StowbaseFront/types/api.gen.ts" "rm -r StowbaseFront/.next"; do
  expect 0 guard-bash.sh "$(bash_cmd "$c")"
done
[ -n "$migration" ] && expect 2 guard-bash.sh "$(bash_cmd "sed -i s/a/b/ $migration")"
for c in "echo x > StowbaseAPI/src/main/resources/db/migration/V9999__new.sql" "cat docs/openapi/stowbase-api.json" \
         "sed -n 1p StowbaseAPI/src/main/jooq/X.java" "cd StowbaseAPI && ./gradlew jooqCodegen" "git checkout -- docs/openapi/stowbase-api.json"; do
  expect 0 guard-bash.sh "$(bash_cmd "$c")"
done

# ── guard-bash: 분해 우회(리뷰 사례) — 줄바꿈·따옴표 안 명령 치환·앞의 rm -rf·cd 뒤 상대 경로 ──
nl=$'\n'
for c in "cd StowbaseAPI${nl}cat .env" "git status${nl}git push -f origin main" "ls${nl}sed -i s/a/b/ StowbaseAPI/src/main/jooq/X.java" \
         'x="$(cat .env)"' 'echo "$(cat .env)"' 'echo "`cat .env`"' "diff <(cat .env) .env.example" \
         "rm -rf build && cat .env" "rm -rf build; sed -i s/a/b/ StowbaseAPI/src/main/jooq/X.java" "(cat .env)" \
         "true;(cat .env)" "true&&(cat .env)" "cat <<EOF${nl}\$(cat .env)${nl}EOF" "cat <<EOF${nl}\`cat .env\`${nl}EOF" \
         "cat <<< hello${nl}cat .env" "< .env cat" "<.env cat" "mv docs/openapi/stowbase-api.json /tmp/x.json" \
         "mv StowbaseAPI/src/main/jooq/X.java /tmp/" "echo \"<<EOF\"${nl}cat .env" "if true; then cat .env; fi" \
         "for f in a; do cat .env; done" "while true; do grep K .env; done" "{ cat .env; }" "! cat .env" \
         "cp /tmp/stowbase-api.json docs/openapi/" "cp /tmp/Tables.java StowbaseAPI/src/main/jooq/com/stowbase/jooq/"; do
  expect 2 guard-bash.sh "$(bash_cmd "$c")"
done
expect ask guard-bash.sh "$(bash_cmd "ls${nl}rm -rf build")"
[ -n "$migration" ] && expect 2 guard-bash.sh "$(bash_cmd "cd StowbaseAPI && sed -i s/x/y/ src/main/resources/db/migration/${migration##*/}")"
# 정상 작업은 막지 않는다 — .env 로 쓰기, heredoc 본문의 .env 언급
for c in "cat .env.example > .env" "grep -v X .env.example > .env.local" \
         "cat > ENV_VARIABLES.md <<'EOF'${nl}.env.local 에 값을 넣는다${nl}cat .env${nl}EOF" \
         "cat <<'EOF'${nl}\$(cat .env)${nl}EOF" \
         "git commit -m \"\$(cat <<'EOF'${nl}fix .env docs${nl}EOF${nl})\""; do
  expect 0 guard-bash.sh "$(bash_cmd "$c")"
done

# ── guard-bash: 래퍼의 옵션·인자, glob, cwd·cd, 디렉터리째 삭제·이동 ──
for c in "timeout 5 cat .env" "timeout -s KILL 5 cat .env" "env -u UNUSED cat .env" "nice -n 5 cat .env" \
         "sudo -u root cat .env" "env -S 'cat .env'" "env A=1 cat .env" \
         "cat .env*" "cat .en[v]" "cat .en?" "cat StowbaseAPI/.env.*" \
         "cd docs/openapi && echo x > stowbase-api.json" "cd docs && rm openapi/stowbase-api.json" \
         "cd StowbaseAPI/src/main && sed -i s/a/b/ jooq/x.java" "echo x > docs/openapi/*.json" \
         "rm -r docs/openapi" "rm -r docs" "rm -rf StowbaseAPI/src/main/jooq" "rm -r StowbaseAPI" "mv docs/openapi /tmp/x" \
         "cd docs && rm -r openapi" "time -p cat .env" "cat .env{,.local}" "cat .e{n,}v" "cat .en[^a]" \
         "cd docs && cp /tmp/stowbase-api.json openapi" "cd docs && mv /tmp/stowbase-api.json openapi" \
         "(cd StowbaseAPI && ./gradlew build); rm -r docs/openapi" "(cd /tmp) && rm -r docs" \
         "cd /tmp && cd - && rm -r docs/openapi" "pushd /tmp && popd && rm -r docs/openapi" \
         "mv -t /tmp docs/openapi" "mv --target-directory=/tmp docs/openapi" "rm -r .." \
         "cp -r /tmp/openapi docs/" "rsync -a /tmp/openapi/ docs/openapi/" "find docs/openapi -delete" "find docs -delete" "find docs/openapi -name '*.json' -delete" \
         "find docs -name '*.json' -delete" "find . -type f -delete" "rsync -t .env /tmp/x" \
         "rsync -t /tmp/x.json docs/openapi/stowbase-api.json" "rsync -tr /tmp/gen/ docs/openapi/" \
         "cd /tmp || rm -r docs/openapi" "cd /nonexistent-dir; rm -r docs/openapi" \
         "find . -iname '*.JSON' -delete" "find -L . -delete" "if true; then cd /tmp; fi; rm -r docs/openapi" \
         "case x in a) cd /tmp;; esac; rm -r docs" \
         "grep ';' .env" "cat ';' .env" "cat '&' .env" "echo \"a|b\" && cat .env" "grep \\; .env" \
         "find . -type f -not -name '*.class' -delete" "find . ! -name '*.class' -delete" \
         "find . -name '*.class' -o -type f -delete" "find . -not -type d -delete" \
         "x=\$(cd docs && rm -r openapi)" "echo \$(cd StowbaseAPI && rm -r src/main/jooq)" \
         "true && \\${nl}  cat .env" "git status && \\${nl}git push -f origin main" "sudo \\${nl}cat .env" \
         "cd StowbaseAPI && \\${nl}  rm -r src/main/jooq" "cat '>' .env" "grep KEY '>>' .env" \
         "find docs/openapi -exec rm {} \\;" "find docs -name '*.json' -exec rm -f {} +" \
         "cd \"\$(git rev-parse --show-toplevel)\" && rm -r docs" \
         "find . -type d -name jooq -exec rm -rf {} +" "find . -name openapi -exec rm -r {} +" \
         "find . -name '*.class' -delete && cat .env" \
         "rm docs/open*/stowbase-api.json" "rm -r doc?/openapi"; do
  expect 2 guard-bash.sh "$(bash_cmd "$c")"
done
in_dir=$root/docs/openapi expect 2 guard-bash.sh "$(bash_cmd "echo x > stowbase-api.json")"
in_dir=$root/docs/openapi expect 2 guard-bash.sh "$(bash_cmd "rm -r .")"
in_dir=$root/docs/openapi expect 0 guard-bash.sh "$(bash_cmd "cat stowbase-api.json")"
# 훅 cwd 가 저장소 밖이어도 저장소로 cd 하거나 절대 경로를 쓰면 본다
in_dir=/tmp expect 2 guard-bash.sh "$(bash_cmd "cd $root && rm -r docs/openapi")"
in_dir=/tmp expect 2 guard-bash.sh "$(bash_cmd "rm -r $root/docs")"
for c in "timeout 5 cat .env.example" "nice -n 5 ./gradlew test" "timeout 600 ./gradlew test" "cat *" "ls .e*" \
         "cd StowbaseAPI && ./gradlew openapiExport" "cd docs && cat openapi/stowbase-api.json" "rm -r StowbaseAPI/build" \
         "mv docs/openapi/README.md.bak /tmp/x" "cd /tmp && rm -r foo" "cd /tmp && rm -r docs" "cd /tmp && rm -r ." \
         "(cd StowbaseAPI && ./gradlew test) && cd /tmp && rm -r docs" "find . -type d -empty -delete" "find . -name '*.class' -exec rm {} \\;" "git commit -m 'fix; docs (a|b)'" \
         "grep '>' docs/openapi/stowbase-api.json" "find . \\( -name '*.class' -o -name '*.tmp' \\) -delete" \
         "./gradlew test \\${nl}  --info" "find . -name '*.class' -delete && echo done" \
         "find . -type d -empty -delete; ls" "find . -name '*.class' -exec rm {} \\; && ./gradlew test" \
         "if true; then find . -name '*.tmp' -delete; fi; ls" \
         "echo 'cd /tmp' && cat README.md" "cp -r src/a docs/" "rsync -a dist/ /tmp/out/" \
         "find . -name '*.class' -delete" "mv -t /tmp a.txt"; do
  expect 0 guard-bash.sh "$(bash_cmd "$c")"
done

# ── guard-bash: rm -rf 는 확인 ──
for c in "rm -rf build" "rm -fr build" "rm -r -f build" "rm --recursive --force build" \
         "cd StowbaseAPI/build && rm -rf *" "cd /tmp/x && rm -rf ./*" "echo \$(cd StowbaseAPI/build && rm -rf *)"; do
  expect ask guard-bash.sh "$(bash_cmd "$c")"
done
expect 0 guard-bash.sh "$(bash_cmd "rm a.txt")"

# ── guard-files: Edit·Write 대상 ──
expect 2 guard-files.sh "$(file StowbaseAPI/src/main/jooq/com/stowbase/jooq/Tables.java)"
expect 2 guard-files.sh "$(file docs/openapi/stowbase-api.json)"
expect 2 guard-files.sh "$(file StowbaseFront/types/api.gen.ts)"
expect 0 guard-files.sh "$(file StowbaseFront/types/api.ts)"
[ -n "$migration" ] && expect 2 guard-files.sh "$(file "StowbaseAPI/src/main/resources/db/migration/${migration##*/}")"
expect 0 guard-files.sh "$(file StowbaseAPI/src/main/resources/db/migration/V9999__new.sql)"
expect 0 guard-files.sh "$(file StowbaseAPI/src/main/java/com/stowbase/X.java)"

# ── guard-secrets: Read·Grep ──
expect 2 guard-secrets.sh "$(file .env)"
expect 2 guard-secrets.sh "$(file StowbaseInstaller/.env.prod)"
expect 2 guard-secrets.sh '{"pattern":"KEY","glob":"**/.env*"}'
expect 0 guard-secrets.sh "$(file .env.example)"
expect 0 guard-secrets.sh '{"pattern":"KEY","glob":"**/.env.example"}'

# ── remind-openapi: API 컨트롤러·DTO 편집 알림 ──
expect 2 remind-openapi.sh "$(file StowbaseAPI/src/main/java/com/stowbase/drive/adapter/in/web/file/controller/FileController.java)"
expect 2 remind-openapi.sh "$(file StowbaseAPI/src/main/java/com/stowbase/api/v1/file/request/FileUpdateRequest.java)"
expect 2 remind-openapi.sh "$(file StowbaseAPI/src/main/java/com/stowbase/api/page/response/PageResponse.java)"
expect 2 remind-openapi.sh "$(file StowbaseAPI/src/main/java/com/stowbase/identity/user/dto/ProfileImageResult.java)"
expect 2 remind-openapi.sh "$(file StowbaseAPI/src/main/java/com/stowbase/api/v1/admin/user/pendingdelete/controller/X.java)"
expect 2 remind-openapi.sh "$(file StowbaseAPI/src/main/java/com/stowbase/identity/oauth2/connection/controller/OAuth2ConnectionController.java)"
expect 2 remind-openapi.sh "$(file StowbaseAPI/src/main/java/com/stowbase/drive/weboffice/httpstorage/HttpStorageSessionController.java)"
expect 0 remind-openapi.sh "$(file StowbaseAPI/src/main/java/com/stowbase/drive/application/file/FileDownloadUseCase.java)"
expect 0 remind-openapi.sh "$(file StowbaseAPI/src/test/java/com/stowbase/drive/adapter/in/web/file/controller/FileControllerTest.java)"
expect 0 remind-openapi.sh "$(file docs/openapi/stowbase-api.json)"

# ── format-changed: StowbaseFront 파일 포맷(항상 exit 0 이라 결과 파일로 본다). node_modules 가 없으면(CI hooks 잡) 건너뜀 ──
if [ -x "$root/StowbaseFront/node_modules/.bin/prettier" ]; then
  for ext in js jsx ts tsx; do
    count=$((count + 1))
    tmp="$root/StowbaseFront/tests/.format-hook-case.$ext"
    printf 'export const x = {a:1}\n' > "$tmp"
    jq -nc --arg f "$tmp" '{tool_input: {file_path: $f}}' | "$dir/format-changed.sh" 2>/dev/null
    if ! grep -qx 'export const x = { a: 1 };' "$tmp"; then
      echo "FAIL [format-changed.sh] .$ext 가 포맷되지 않음: $(cat "$tmp")"; fail=$((fail + 1))
    fi
    rm -f "$tmp"
  done
else
  echo "참고: StowbaseFront/node_modules 가 없어 format-changed 사례를 건너뜀"
fi

# ── .githooks/pre-push: 임시 저장소에서 실제 git push 로 부른다(git 이 넘기는 GIT_DIR 까지 그대로) ──
# npm·node·gradlew 는 가짜다 — api:types 는 docs/openapi 를 복사하고, gradlew 는 GIT_DIR 이 새어 들어오면 실패한다
sandbox=$(mktemp -d); trap 'rm -rf "$sandbox"' EXIT
main=$sandbox/main; linked=$sandbox/linked
push_case() {  # push_case <기대: 0|1> <작업 폴더> <설명> [출력에 있어야 할 문구]
  count=$((count + 1))
  local out code
  out=$(cd "$2" && PATH="$sandbox/bin:$PATH" git push origin "HEAD:refs/heads/case-$count" 2>&1); code=$?
  if [ $code -ne "$1" ] || ! grep -qF -- "${4:-[pre-push] 통과}" <<< "$out"; then
    echo "FAIL [pre-push] $3: 기대 $1, 실제 $code"; sed 's/^/    /' <<< "$out"; fail=$((fail + 1))
  fi
}
(
  set -e
  mkdir -p "$sandbox/bin" "$main"/{.githooks,StowbaseAPI,StowbaseFront/types,docs/openapi}
  printf '#!/bin/sh\n[ "$3" != api:types ] || cp ../docs/openapi/api.json types/api.gen.ts\n' > "$sandbox/bin/npm"
  printf '#!/bin/sh\n' > "$sandbox/bin/node"
  printf '#!/bin/sh\n[ -z "${GIT_DIR+x}" ] || { echo "GIT_DIR 누출" >&2; exit 1; }\n' > "$main/StowbaseAPI/gradlew"
  chmod +x "$sandbox/bin/"* "$main/StowbaseAPI/gradlew"
  cp "$root/.githooks/pre-push" "$main/.githooks/"
  echo v1 | tee "$main/docs/openapi/api.json" > "$main/StowbaseFront/types/api.gen.ts"
  echo node_modules > "$main/.gitignore"
  git init -q --bare "$sandbox/remote.git"
  git init -q -b main "$main"; cd "$main"
  git config user.name test; git config user.email test@example.com; git config commit.gpgsign false
  git config core.hooksPath .githooks
  git remote add origin "$sandbox/remote.git"
  git add -A; git commit -qm base; git update-ref refs/remotes/origin/main HEAD
  touch StowbaseFront/a; git add -A; git commit -qm change
  git worktree add -q -b linked "$linked"
  for d in "$main" "$linked"; do
    mkdir -p "$d/StowbaseFront/node_modules/.bin"
    cp "$sandbox/bin/node" "$d/StowbaseFront/node_modules/.bin/openapi-typescript"
  done
) > "$sandbox/setup.log" 2>&1
if [ $? -eq 0 ]; then   # if ( … ) 로 묶으면 안쪽 set -e 가 무시된다
  push_case 0 "$main" "본 체크아웃"
  push_case 0 "$linked" "linked worktree"
  touch "$linked/StowbaseAPI/a"; git -C "$linked" add -A; git -C "$linked" commit -qm backend
  push_case 0 "$linked" "linked worktree 의 백엔드 변경(gradle 에 GIT_DIR 을 넘기지 않는다)"
  echo v2 > "$linked/docs/openapi/api.json"; git -C "$linked" commit -qam drift
  push_case 1 "$linked" "linked worktree 의 실제 타입 drift" "생성 타입이 docs/openapi 와 다르다"
else
  count=$((count + 1)); fail=$((fail + 1)); echo "FAIL [pre-push] 임시 저장소 준비 실패"; cat "$sandbox/setup.log"
fi

[ -z "$migration" ] && echo "경고: origin/main 의 마이그레이션을 찾지 못해 기존 마이그레이션 사례를 건너뜀('git fetch origin main')"
echo "훅 테스트: $((count - fail))/$count 통과"
[ $fail -eq 0 ]
