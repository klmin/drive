#!/usr/bin/env bash
# Notification / Stop: 디스코드로 알린다.
#   approval → Claude 가 권한 승인이나 입력을 기다릴 때 (STOWBASE_DISCORD_WEBHOOK_APPROVAL)
#   done     → Claude 가 응답을 끝냈을 때               (STOWBASE_DISCORD_WEBHOOK_DONE)
# 웹훅 URL 은 비밀값이라 커밋하지 않는다. .claude/settings.local.json 의 "env" 나 셸 환경 변수로 넣는다.
# URL 이 없으면 아무것도 하지 않는다(팀원 환경에 영향 없음). 전송 실패로 작업을 막지 않는다.
set -u

kind=${1:-done}
input=$(cat)

case "$kind" in
  approval) url=${STOWBASE_DISCORD_WEBHOOK_APPROVAL:-}; title="🔔 Claude 승인 필요" ;;
  *)        url=${STOWBASE_DISCORD_WEBHOOK_DONE:-};     title="✅ Claude 완료" ;;
esac
[ -n "$url" ] || exit 0

branch=$(git -C "${CLAUDE_PROJECT_DIR:-.}" branch --show-current 2>/dev/null || true)

payload=$(KIND="$kind" TITLE="$title" BRANCH="$branch" INPUT="$input" python3 - <<'PY'
import json, os

data = json.loads(os.environ.get("INPUT") or "{}")
kind, title, branch = os.environ["KIND"], os.environ["TITLE"], os.environ["BRANCH"]

def last_assistant_text(path):
    # 마지막 응답의 앞부분을 요약으로 쓴다. 기록 형식이 바뀌어도 알림은 보내도록 실패는 무시한다.
    try:
        with open(path, encoding="utf-8") as f:
            lines = f.readlines()
    except (OSError, TypeError):
        return ""
    for line in reversed(lines):
        try:
            entry = json.loads(line)
        except ValueError:
            continue
        if entry.get("type") != "assistant":
            continue
        content = entry.get("message", {}).get("content", [])
        texts = [c.get("text", "") for c in content if isinstance(c, dict) and c.get("type") == "text"]
        text = "\n".join(t for t in texts if t).strip()
        if text:
            return text
    return ""

if kind == "approval":
    body = data.get("message") or "확인이 필요합니다."
else:
    body = last_assistant_text(data.get("transcript_path")) or "작업이 끝났습니다."

body = body if len(body) <= 1500 else body[:1500] + "…"
where = f"stowbase · {branch}" if branch else "stowbase"
print(json.dumps({"content": f"**{title}** ({where})\n{body}", "allowed_mentions": {"parse": []}}))
PY
) || exit 0

curl -s -m 5 -o /dev/null -H "Content-Type: application/json" -d "$payload" "$url" || true
exit 0
