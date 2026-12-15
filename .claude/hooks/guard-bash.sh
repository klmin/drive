#!/usr/bin/env bash
# PreToolUse(Bash): 위험한 명령을 막거나 확인을 받는다. settings.json 의 deny 는 앞부분 일치라
# 'git push origin main --force', 'rm -fr x' 같은 변형을 못 잡아서 명령 전체를 검사한다.
#   강제 push(--force, -f, +refspec)              → 막음. --force-with-lease 는 허용
#   .env 류를 읽는 명령(cat·grep·source·< 등)      → 막음. .env.example 등 예시 파일과 'cp .env.example .env' 는 허용
#   보호 파일에 쓰는 명령(sed -i·>·tee·cp·mv·rm)   → 막음. jOOQ 생성 코드·OpenAPI 문서·main 에 있는 마이그레이션(guard-files.sh 와 같은 대상)
#   rm 에 r·f 옵션이 함께 있음                     → 사용자에게 확인(ask)
# 한계: 변수·스크립트·별칭으로 감싼 명령, 목록에 없는 프로그램(python 등)으로 읽고 쓰는 것까지는 못 잡는다.
#       최종 방어는 CI(jooqVerify·OpenApiExportTest·마이그레이션 수정 검사)와 GitHub Ruleset 이다.
# 판정 규칙은 test-hooks.sh 가 검사한다 — 규칙을 바꾸면 그 사례도 같이 고친다.
set -u
. "$(dirname "$0")/lib.sh"

cmd=$(tool_input command) || fail_closed

verdict=$(CMD="$cmd" HOOK_INPUT="$hook_input" python3 - <<'PY' 2>/dev/null || echo "parse-error"
import json, os, re, shlex, subprocess

cmd = os.environ["CMD"]
try:
    cwd = json.loads(os.environ.get("HOOK_INPUT") or "{}").get("cwd") or os.getcwd()
except ValueError:
    cwd = os.getcwd()
# 명령 치환·서브셸($(...), `...`, ( ... )) 안의 명령도 따로 본다 — 경계를 명령 구분자로 바꾼다
cmd = re.sub(r"\$\(|`|[()]", " ; ", cmd)
try:
    lexer = shlex.shlex(cmd, posix=True, punctuation_chars=";&|<>")
    lexer.whitespace_split = True
    tokens = list(lexer)
except ValueError:
    tokens = cmd.split()

SEPARATORS = {"&&", "||", ";", "|", "&", "|&", ";;"}
REDIRECT_IN = {"<", "<<<"}
REDIRECT_OUT = {">", ">>", ">|", "&>", "&>>"}
READERS = {"cat", "tac", "less", "more", "head", "tail", "grep", "egrep", "fgrep", "rg", "ag", "awk", "gawk",
           "sed", "cut", "sort", "uniq", "nl", "od", "xxd", "hexdump", "strings", "base64", "bat", "batcat",
           "source", ".", "diff", "cmp", "comm", "paste", "jq", "yq", "vi", "vim", "nano", "view", "wc", "column"}
COPIERS = {"cp", "mv", "scp", "rsync", "install", "ln"}


def is_secret_env(path):
    name = path.rstrip("/").rsplit("/", 1)[-1]
    if name in (".env.example", ".env.sample", ".env.template"):
        return False
    return name == ".env" or name.startswith(".env.")


def repo_rel(path):
    full = os.path.normpath(os.path.join(cwd, path))
    try:
        top = subprocess.run(["git", "-C", os.path.dirname(full) if os.path.isdir(os.path.dirname(full)) else cwd,
                              "rev-parse", "--show-toplevel"], capture_output=True, text=True, check=True).stdout.strip()
    except (subprocess.CalledProcessError, OSError):
        return None, None
    return top, os.path.relpath(full, top)


def in_main(top, rel):
    for ref in ("origin/main", "main"):
        if subprocess.run(["git", "-C", top, "rev-parse", "--verify", "-q", ref], capture_output=True).returncode == 0:
            return subprocess.run(["git", "-C", top, "cat-file", "-e", f"{ref}:{rel}"], capture_output=True).returncode == 0
    return True  # main 을 찾지 못하면 판단할 수 없으므로 보호 대상으로 본다(guard-files.sh 와 같다)


def protected(path):
    p = path.replace("\\", "/")
    if "src/main/jooq/" in p or p.endswith("src/main/jooq"):
        return "jooq"
    if re.search(r"(^|/)docs/openapi/[^/]*\.json$", p):
        return "openapi"
    if re.search(r"(^|/)db/migration/V[^/]*\.sql$", p):
        top, rel = repo_rel(p)
        if top is None or in_main(top, rel):
            return "migration"
    return None


segments, cur = [], []
for t in tokens:
    if t in SEPARATORS:
        segments.append(cur); cur = []
    else:
        cur.append(t)
segments.append(cur)

out = "ok"
for seg in segments:
    seg = [t for t in seg if not re.match(r"^[A-Za-z_][A-Za-z0-9_]*=", t)]  # 앞의 VAR=val 제거
    while seg and seg[0] in ("sudo", "command", "exec", "nohup", "time", "env"):
        seg = seg[1:]
    if not seg:
        continue
    prog = seg[0].rsplit("/", 1)[-1]
    args = seg[1:]
    operands = [a for a in args if not a.startswith("-")]

    if prog == "git" and "push" in seg:
        pargs = seg[seg.index("push") + 1:]
        if any(a == "--force" or a == "-f" or (re.match(r"^-[a-zA-Z]*f[a-zA-Z]*$", a) and not a.startswith("--"))
               or (a.startswith("+") and len(a) > 1) for a in pargs):
            out = "force-push"; break

    # 리다이렉트: 읽기(< .env), 쓰기(> 보호 파일)
    for i, t in enumerate(seg):
        target = seg[i + 1] if i + 1 < len(seg) else ""
        if t in REDIRECT_IN and is_secret_env(target):
            out = "secret-read"
        if t in REDIRECT_OUT and protected(target):
            out = "protected:" + protected(target)
    if out != "ok":
        break

    if prog in READERS and any(is_secret_env(a) for a in operands):
        out = "secret-read"; break
    if prog in COPIERS and len(operands) >= 2 and any(is_secret_env(a) for a in operands[:-1]):
        out = "secret-read"; break  # .env 를 다른 곳으로 옮겨 읽는 우회. .env 로 복사(cp .env.example .env)는 허용

    writes = []
    if prog in ("sed", "perl") and any(a == "-i" or a.startswith("-i") or a.startswith("--in-place") or re.match(r"^-[a-zA-Z]*i", a) for a in args):
        writes = operands
    elif prog in ("tee", "rm", "truncate", "shred"):
        writes = operands
    elif prog in COPIERS and len(operands) >= 2:
        writes = [operands[-1]]
    hit = next((protected(w) for w in writes if protected(w)), None)
    if hit:
        out = "protected:" + hit; break

    if prog == "rm":
        flags = "".join(a.lstrip("-") for a in args if a.startswith("-") and not a.startswith("--"))
        longs = {a for a in args if a.startswith("--")}
        if ("r" in flags or "R" in flags or "--recursive" in longs) and ("f" in flags or "--force" in longs):
            out = "rm-rf"
print(out)
PY
)

case "$verdict" in
  force-push)
    echo "강제 push 는 막혀 있습니다. 이력을 덮어써야 하면 --force-with-lease 를 쓰고, main 에는 강제 push 하지 않습니다." >&2
    exit 2 ;;
  secret-read)
    echo ".env 류는 비밀값이 있을 수 있어 읽지 않습니다. 필요한 키는 .env.example 로 확인하고, 비밀값은 사람에게 요청하세요." >&2
    exit 2 ;;
  protected:jooq)
    echo "jOOQ 생성 코드는 직접 고치지 않습니다. 마이그레이션을 고친 뒤 'cd DriveAPI && ./gradlew jooqCodegen' 으로 다시 만드세요." >&2
    exit 2 ;;
  protected:openapi)
    echo "OpenAPI 문서는 직접 고치지 않습니다. 컨트롤러를 고친 뒤 'cd DriveAPI && ./gradlew openapiExport' 로 다시 만드세요." >&2
    exit 2 ;;
  protected:migration)
    echo "main 에 이미 있는 마이그레이션은 고치지 않습니다. 새 V 파일을 만드세요(.claude/skills/add-migration)." >&2
    exit 2 ;;
  rm-rf)
    printf '%s\n' '{"hookSpecificOutput":{"hookEventName":"PreToolUse","permissionDecision":"ask","permissionDecisionReason":"rm -r -f 계열 명령입니다. 지울 대상이 맞는지 확인하세요."}}'
    exit 0 ;;
  parse-error)
    echo "명령을 검사하지 못해 안전을 위해 막았습니다. python3 가 필요합니다(.claude/hooks/guard-bash.sh)." >&2
    exit 2 ;;
esac
exit 0
