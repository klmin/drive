#!/usr/bin/env bash
# SessionStart: git 훅(.githooks/pre-push)을 켠다. clone 마다 'git config core.hooksPath .githooks' 를 잊으면
# push 전 검사 없이 올라가서 둔다. 비어 있을 때만 켠다 — 개발자가 따로 둔 훅 경로는 덮어쓰지 않고 안내만 한다.
# 실패해도 세션은 막지 않는다.
set -u
root=${CLAUDE_PROJECT_DIR:-.}
[ -d "$root/.githooks" ] || exit 0
# 조회는 모든 범위(전역·시스템 포함)에서 한다 — 전역으로 둔 개인·조직 훅 경로도 덮어쓰지 않는다. 쓸 때만 저장소 범위
current=$(git -C "$root" config core.hooksPath 2>/dev/null || true)
[ "$current" = ".githooks" ] && exit 0
if [ -n "$current" ]; then
  echo "core.hooksPath 가 '$current' 로 설정돼 있어 바꾸지 않았습니다. 저장소 pre-push 검사(.githooks/pre-push)를 쓰려면 그 훅에서 함께 부르세요."
  exit 0
fi
if git -C "$root" config --local core.hooksPath .githooks 2>/dev/null; then
  echo "git 훅을 켰습니다(core.hooksPath=.githooks) — push 전에 .githooks/pre-push 가 바뀐 쪽을 검사합니다."
fi
exit 0
