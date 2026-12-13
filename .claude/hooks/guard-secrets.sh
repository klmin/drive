#!/usr/bin/env bash
# PreToolUse(Read): .env 와 그 변형(.env.local, .env.prod 등)을 AI 가 읽지 못하게 막는다. .env.example 은 허용.
# 내용이 모델 맥락·대화 기록에 들어가고 코드·커밋에 옮겨 적힐 수 있어서다.
# 앱·docker compose 가 실행 중에 읽는 것은 막지 않는다(프로그램이 읽지 AI 가 읽는 게 아니다).
# Bash(cat 등)로 읽는 것은 이 훅에 걸리지 않는다 — AGENTS.md 지침으로 막는다.
set -u

file=$(python3 -c 'import json,sys; print(json.load(sys.stdin).get("tool_input",{}).get("file_path",""))')
name=${file##*/}

case "$name" in
  .env.example|.env.sample|.env.template) exit 0 ;;
  .env|.env.*)
    echo "$name 은 비밀값이 있을 수 있어 읽지 않습니다. 필요한 키는 .env.example 로 확인하고, 로컬 값만 채우세요. 비밀값은 사람에게 요청하세요." >&2
    exit 2 ;;
esac
exit 0
