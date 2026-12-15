#!/usr/bin/env bash
# PreToolUse(Bash): 위험한 명령을 막거나 확인을 받는다. settings.json 의 deny 는 앞부분 일치라
# 'git push origin main --force', 'rm -fr x' 같은 변형을 못 잡아서 명령 전체를 검사한다.
#   강제 push(--force, -f, +refspec)              → 막음. --force-with-lease 는 허용
#   .env 류를 읽는 명령(cat·grep·source·< 등)      → 막음. .env.example 등 예시 파일과 'cp .env.example .env' 는 허용
#   보호 파일에 쓰는 명령(sed -i·>·tee·cp·mv·rm)   → 막음. jOOQ 생성 코드·OpenAPI 문서·main 에 있는 마이그레이션(guard-files.sh 와 같은 대상·예외 변수)
# 줄바꿈·서브셸·명령 치환($(...), `...`, 따옴표 안 포함)도 각각 한 명령으로 보고, heredoc 본문은 데이터라 검사하지 않는다.
# 한 명령 줄에 차단과 rm -rf 확인이 같이 있으면 차단이 우선한다.
#   rm 에 r·f 옵션이 함께 있음                     → 사용자에게 확인(ask)
# 한계: 변수·스크립트·별칭으로 감싼 명령, 목록에 없는 프로그램(python 등)으로 읽고 쓰는 것까지는 못 잡는다.
#       최종 방어는 CI(jooqVerify·OpenApiExportTest·마이그레이션 수정 검사)와 GitHub Ruleset 이다.
# 판정 규칙은 test-hooks.sh 가 검사한다 — 규칙을 바꾸면 그 사례도 같이 고친다.
set -u
. "$(dirname "$0")/lib.sh"

cmd=$(tool_input command) || fail_closed

verdict=$(CMD="$cmd" HOOK_INPUT="$hook_input" python3 - <<'PY' 2>/dev/null || echo "parse-error"
import json, os, re, shlex, subprocess

try:
    cwd = json.loads(os.environ.get("HOOK_INPUT") or "{}").get("cwd") or os.getcwd()
except ValueError:
    cwd = os.getcwd()

SEPARATORS = {"&&", "||", ";", "|", "&", "|&", ";;", "\n", "(", ")"}
REDIRECTS = {"<", "<<<", ">", ">>", ">|", "&>", "&>>", "<>", ">&", "<&"}
READ_REDIRECTS = {"<", "<<<", "<>"}
WRITE_REDIRECTS = {">", ">>", ">|", "&>", "&>>", "<>"}
READERS = {"cat", "tac", "less", "more", "head", "tail", "grep", "egrep", "fgrep", "rg", "ag", "awk", "gawk",
           "sed", "cut", "sort", "uniq", "nl", "od", "xxd", "hexdump", "strings", "base64", "bat", "batcat",
           "source", ".", "diff", "cmp", "comm", "paste", "jq", "yq", "vi", "vim", "nano", "view", "wc", "column"}
COPIERS = {"cp", "mv", "scp", "rsync", "install", "ln"}
# 셸 키워드 뒤가 실제 명령이다('then cat .env', 'do cat .env')
KEYWORDS = {"if", "then", "else", "elif", "do", "while", "until", "!", "{", "}", "fi", "done", "esac", "time"}
WRAPPERS = {"sudo", "command", "exec", "nohup", "time", "env", "xargs", "nice", "timeout"}


def quoted_at(line, index):
    """line[index] 가 따옴표 문자열 안인지"""
    quote = None
    for i, c in enumerate(line[:index]):
        if quote:
            if c == quote and (quote == "'" or line[i - 1] != "\\"):
                quote = None
        elif c in "'\"":
            quote = c
    return quote is not None


def strip_heredocs(text):
    """heredoc 본문은 명령이 아니라 데이터다 — 본문 단어(.env 언급 등)로 오탐하지 않게 뺀다.
    다만 구분자를 따옴표로 감싸지 않은 heredoc 은 셸이 본문의 명령 치환을 실행하므로 그 본문은 따로 돌려준다"""
    out, expanded, pending = [], [], []
    for line in text.split("\n"):
        if pending:
            delimiter, quoted = pending[0]
            if line.strip() == delimiter:
                pending.pop(0)
            elif not quoted:
                expanded.append(line)
            continue
        out.append(line)
        pending = [(m.group(2), bool(m.group(1))) for m in re.finditer(r"(?<!<)<<(?!<)-?\s*(['\"]?)([A-Za-z_][A-Za-z0-9_]*)\1", line)
                   if not quoted_at(line, m.start())]  # 따옴표 안의 '<<EOF' 는 heredoc 이 아니다
    return "\n".join(out), "\n".join(expanded)


def substitutions(text):
    """$(...)·`...`·<(...) 의 안쪽 명령을 따옴표와 상관없이 꺼낸다(괄호 짝 맞춤). 바깥은 자리표시로 바꾼다"""
    inner, outer, i = [], [], 0
    while i < len(text):
        if text.startswith("$(", i) or text.startswith("<(", i) or text.startswith(">(", i):
            depth, j = 1, i + 2
            while j < len(text) and depth:
                depth += {"(": 1, ")": -1}.get(text[j], 0)
                j += 1
            inner.append(text[i + 2:j - 1]); outer.append(" __SUBST__ "); i = j
        elif text[i] == "`":
            j = text.find("`", i + 1)
            j = len(text) if j < 0 else j
            inner.append(text[i + 1:j]); outer.append(" __SUBST__ "); i = j + 1
        else:
            outer.append(text[i]); i += 1
    return inner, "".join(outer)


OPERATORS = sorted(["&&", "||", ";;", "|&", ">>", "&>>", "&>", ">|", "<<<", "<<", ">&", "<&", "<>",
                    ";", "&", "|", "<", ">", "(", ")", "\n"], key=len, reverse=True)


def split_operators(token):
    """shlex 는 붙은 구두점(';(' 등)을 한 토큰으로 준다 — 셸 연산자 단위로 다시 나눈다"""
    parts, i = [], 0
    while i < len(token):
        op = next(o for o in OPERATORS if token.startswith(o, i)) if any(token.startswith(o, i) for o in OPERATORS) else token[i]
        parts.append(op); i += len(op)
    return parts


def tokenize(text):
    lexer = shlex.shlex(text, posix=True, punctuation_chars=";&|<>()\n")
    lexer.whitespace = " \t\r"
    lexer.whitespace_split = True
    lexer.commenters = ""
    try:
        tokens = []
        for t in lexer:
            tokens.extend(split_operators(t) if t and all(c in ";&|<>()\n" for c in t) else [t])
        return tokens
    except ValueError:
        return text.replace("\n", " ; ").split()


def commands(text, depth=0):
    """명령 하나하나(토큰 목록)로 나눈다 — 구분자·줄바꿈·서브셸·명령 치환 안쪽까지"""
    body, expanded = strip_heredocs(text)
    inner, outer = substitutions(body)
    inner += substitutions(expanded)[0]  # 따옴표 없는 heredoc 본문의 $(...)·`...` 는 실행된다
    segs, cur = [], []
    for t in tokenize(outer):
        if t in SEPARATORS:
            segs.append(cur); cur = []
        else:
            cur.append(t)
    segs.append(cur)
    if depth < 5:
        for sub in inner:
            segs.extend(commands(sub, depth + 1))
    return segs


def is_secret_env(path):
    name = path.rstrip("/").rsplit("/", 1)[-1]
    if name in (".env.example", ".env.sample", ".env.template"):
        return False
    return name == ".env" or name.startswith(".env.")


_main_migrations = None


def main_migrations():
    """main 에 있는 마이그레이션 파일 이름. main 을 찾지 못하면 None(판단 불가 → 보호)"""
    global _main_migrations
    if _main_migrations is None:
        _main_migrations = False
        try:
            top = subprocess.run(["git", "-C", cwd, "rev-parse", "--show-toplevel"], capture_output=True, text=True, check=True).stdout.strip()
            refs = ["origin/main"] + subprocess.run(["git", "-C", top, "for-each-ref", "--format=%(refname:short)", "refs/remotes/*/main"],
                                                    capture_output=True, text=True).stdout.split()
            for ref in refs:
                r = subprocess.run(["git", "-C", top, "ls-tree", "-r", "--name-only", ref, "DriveAPI/src/main/resources/db/migration/"],
                                   capture_output=True, text=True)
                if r.returncode == 0:
                    _main_migrations = {n.rsplit("/", 1)[-1] for n in r.stdout.split()}
                    break
        except (subprocess.CalledProcessError, OSError):
            pass
    return _main_migrations or None


def protected(path):
    p = path.replace("\\", "/")
    if "src/main/jooq/" in p or p.rstrip("/").endswith("src/main/jooq"):
        return "jooq"
    if re.search(r"(^|/)docs/openapi/[^/]*\.json$", p):
        return "openapi"
    # 경로는 cd 를 거쳐 상대 경로일 수 있으므로 파일 이름으로 본다(guard-files.sh 와 같은 대상, 같은 예외 변수)
    if re.search(r"(^|/)V[^/]*\.sql$", p) and ("db/migration" in p or "/" not in p) and os.environ.get("DRIVE_ALLOW_MIGRATION_EDIT") != "1":
        names = main_migrations()
        if names is None or p.rsplit("/", 1)[-1] in names:
            return "migration"
    return None


block, ask = None, False
for seg in commands(os.environ["CMD"]):
    # 리다이렉트는 명령 이름 앞에도 올 수 있다('< .env cat') — 먼저 떼어 내고 나머지에서 프로그램을 정한다
    words, reads, writes = [], [], []
    i = 0
    while i < len(seg):
        t = seg[i]
        if t in REDIRECTS:
            target = seg[i + 1] if i + 1 < len(seg) else ""
            if t in READ_REDIRECTS:
                reads.append(target)
            if t in WRITE_REDIRECTS:
                writes.append(target)
            i += 2
            continue
        if t == "<<":  # heredoc 구분자(본문은 이미 뺐다)
            i += 2
            continue
        words.append(t); i += 1
    seg = [t for t in words if not re.match(r"^[A-Za-z_][A-Za-z0-9_]*=", t)]  # 앞의 VAR=val 제거
    while seg and (seg[0] in KEYWORDS or seg[0].rsplit("/", 1)[-1] in WRAPPERS):
        wrapper = seg[0] not in KEYWORDS
        seg = seg[1:]
        while wrapper and seg and seg[0].startswith("-"):
            seg = seg[1:]
    if not seg and not reads and not writes:
        continue
    prog = seg[0].rsplit("/", 1)[-1] if seg else ""
    args = seg[1:]
    operands = [a for a in args if not a.startswith("-")]

    if prog == "git" and "push" in seg:
        pargs = seg[seg.index("push") + 1:]
        if any(a == "--force" or a == "-f" or (re.match(r"^-[a-zA-Z]*f[a-zA-Z]*$", a) and not a.startswith("--"))
               or (a.startswith("+") and len(a) > 1) for a in pargs):
            block = "force-push"; break

    if any(is_secret_env(r) for r in reads):
        block = "secret-read"; break
    if prog in READERS and any(is_secret_env(a) for a in operands):
        block = "secret-read"; break
    if prog in COPIERS and len(operands) >= 2 and any(is_secret_env(a) for a in operands[:-1]):
        block = "secret-read"; break  # .env 를 다른 곳으로 옮겨 읽는 우회. .env 로 복사(cp .env.example .env)는 허용

    if prog in ("sed", "perl") and any(a.startswith("--in-place") or re.match(r"^-[a-zA-Z]*i", a) for a in args):
        writes += operands
    elif prog in ("tee", "rm", "truncate", "shred", "touch"):
        writes += operands
    elif prog == "mv" and len(operands) >= 2:
        writes += operands  # 옮기면 원본도 사라진다 — 원본·목적지 모두 본다
    elif prog in COPIERS and len(operands) >= 2:
        writes.append(operands[-1])
    if prog in COPIERS and len(operands) >= 2:
        # 목적지가 디렉터리면 실제로 쓰이는 파일은 '디렉터리/원본 이름'이다('cp x.json docs/openapi/')
        dest = operands[-1]
        if dest.endswith("/") or os.path.isdir(os.path.join(cwd, dest)):
            writes += [dest.rstrip("/") + "/" + src.rstrip("/").rsplit("/", 1)[-1] for src in operands[:-1]]
    hit = next((protected(w) for w in writes if protected(w)), None)
    if hit:
        block = "protected:" + hit; break

    if prog == "rm":
        flags = "".join(a.lstrip("-") for a in args if a.startswith("-") and not a.startswith("--"))
        longs = {a for a in args if a.startswith("--")}
        if ("r" in flags or "R" in flags or "--recursive" in longs) and ("f" in flags or "--force" in longs):
            ask = True  # 확인만 받는다 — 뒤 명령의 차단 판정이 우선하도록 끝까지 본다
print(block or ("rm-rf" if ask else "ok"))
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
