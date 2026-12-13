#!/usr/bin/env bash
# PreToolUse(Bash): 위험한 명령을 막거나 확인을 받는다. settings.json 의 deny 는 앞부분 일치라
# 'git push origin main --force', 'rm -fr x' 같은 변형을 못 잡아서 명령 전체를 검사한다.
#   강제 push(--force, -f, +refspec) → 막음. --force-with-lease 는 허용
#   rm 에 r·f 옵션이 함께 있음        → 사용자에게 확인(ask)
# 한계: 변수·스크립트·별칭으로 감싼 명령까지는 못 잡는다. main 강제 push 의 최종 방어는 GitHub Ruleset 이다.
set -u
. "$(dirname "$0")/lib.sh"

cmd=$(tool_input command) || fail_closed

verdict=$(CMD="$cmd" python3 - <<'PY' 2>/dev/null || echo "parse-error"
import os, re, shlex
cmd = os.environ["CMD"]
try:
    tokens = shlex.split(cmd, posix=True)
except ValueError:
    tokens = cmd.split()
# 명령 구분자 기준으로 나눠 각 명령을 본다
segments, cur = [], []
for t in tokens:
    if t in ("&&", "||", ";", "|", "&"):
        segments.append(cur); cur = []
    else:
        cur.append(t)
segments.append(cur)
out = "ok"
for seg in segments:
    seg = [t for t in seg if not re.match(r"^[A-Za-z_][A-Za-z0-9_]*=", t)]  # 앞의 VAR=val 제거
    if not seg: continue
    if seg[0] == "git" and "push" in seg:
        args = seg[seg.index("push")+1:]
        if any(a == "--force" or a == "-f" or (re.match(r"^-[a-zA-Z]*f[a-zA-Z]*$", a) and not a.startswith("--")) or (a.startswith("+") and len(a) > 1) for a in args):
            out = "force-push"; break
    if seg[0] == "rm":
        flags = "".join(a.lstrip("-") for a in seg[1:] if a.startswith("-") and not a.startswith("--"))
        longs = {a for a in seg[1:] if a.startswith("--")}
        if ("r" in flags or "R" in flags or "--recursive" in longs) and ("f" in flags or "--force" in longs):
            out = "rm-rf"
print(out)
PY
)

case "$verdict" in
  force-push)
    echo "강제 push 는 막혀 있습니다. 이력을 덮어써야 하면 --force-with-lease 를 쓰고, main 에는 강제 push 하지 않습니다." >&2
    exit 2 ;;
  rm-rf)
    printf '%s\n' '{"hookSpecificOutput":{"hookEventName":"PreToolUse","permissionDecision":"ask","permissionDecisionReason":"rm -r -f 계열 명령입니다. 지울 대상이 맞는지 확인하세요."}}'
    exit 0 ;;
  parse-error)
    echo "명령을 검사하지 못해 안전을 위해 막았습니다. python3 가 필요합니다(.claude/hooks/guard-bash.sh)." >&2
    exit 2 ;;
esac
exit 0
