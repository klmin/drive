#!/usr/bin/env bash
# SessionStart: git 훅(.githooks/pre-push)을 켠다. clone 마다 'git config core.hooksPath .githooks' 를 잊으면
# push 전 검사 없이 올라가서 둔다. 이미 켜져 있으면 아무것도 안 한다. 실패해도 세션은 막지 않는다.
set -u
root=${CLAUDE_PROJECT_DIR:-.}
[ -d "$root/.githooks" ] || exit 0
current=$(git -C "$root" config --local core.hooksPath 2>/dev/null || true)
[ "$current" = ".githooks" ] && exit 0
if git -C "$root" config --local core.hooksPath .githooks 2>/dev/null; then
  echo "git 훅을 켰습니다(core.hooksPath=.githooks) — push 전에 .githooks/pre-push 가 바뀐 쪽을 검사합니다."
fi
exit 0
