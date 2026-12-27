#!/usr/bin/env python3
"""PreToolUse 훅: main 전용 브랜치 정책과 파괴적 Git 명령 차단.

입력: Claude Code가 stdin으로 전달하는 훅 JSON (tool_name=Bash)
출력: permissionDecision(deny | ask) JSON. 해당 사항이 없으면 아무것도 출력하지 않는다.

- deny: 저장소 정책상 허용되지 않는 명령
- ask : 사용자의 명시적 승인이 필요한 명령 (commit, push 등)
- "allow"는 절대 반환하지 않는다. 기존 권한 확인 절차를 우회하지 않기 위해서다.

셸 문법을 완전히 해석하지는 않는 최선 노력(best-effort) 방어선이며,
.claude/settings.json의 permissions 규칙과 함께 동작한다.
"""

from __future__ import annotations

import json
import os
import re
import subprocess
import sys
from dataclasses import dataclass, field

MAIN = "main"
SHELLS = {"bash", "sh", "zsh", "dash"}
PREFIXES = {"sudo", "command", "nohup", "time", "exec", "builtin", "then", "do", "else", "if", "while", "until", "!", "{"}
GIT_VALUE_OPTIONS = {"-C", "-c", "--git-dir", "--work-tree", "--namespace", "--config-env", "--exec-path"}


@dataclass
class Verdict:
    decision: str
    reason: str


@dataclass
class Script:
    """따옴표와 heredoc을 고려해 분리한 단순 명령 목록과, 재귀 검사 대상 문자열."""

    commands: list[list[str]] = field(default_factory=list)
    nested: list[str] = field(default_factory=list)


def deny(reason: str) -> Verdict:
    return Verdict("deny", f"[git-guard] {reason}")


def ask(reason: str) -> Verdict:
    return Verdict("ask", f"[git-guard] {reason}")


def read_substitution(text: str, start: int) -> tuple[str, int]:
    """`$(` 바로 뒤 위치에서 짝이 맞는 `)`까지 읽는다."""
    depth, i, quote = 1, start, ""
    while i < len(text):
        char = text[i]
        if quote:
            if char == "\\" and quote == '"':
                i += 1
            elif char == quote:
                quote = ""
        elif char in "'\"":
            quote = char
        elif char == "\\":
            i += 1
        elif char == "(":
            depth += 1
        elif char == ")":
            depth -= 1
            if depth == 0:
                return text[start:i], i + 1
        i += 1
    return text[start:], len(text)


def parse(text: str) -> Script:
    script = Script()
    words: list[str] = []
    word: list[str] = []
    in_word = False
    heredocs: list[tuple[str, bool]] = []
    i, size = 0, len(text)

    def end_word() -> None:
        nonlocal in_word
        if in_word:
            words.append("".join(word))
            word.clear()
            in_word = False

    def end_command() -> None:
        end_word()
        if words:
            script.commands.append(words.copy())
            words.clear()

    while i < size:
        char = text[i]
        if char == "\\" and i + 1 < size:
            if text[i + 1] != "\n":
                word.append(text[i + 1])
                in_word = True
            i += 2
        elif char == "'":
            end = text.find("'", i + 1)
            end = size if end < 0 else end
            word.append(text[i + 1 : end])
            in_word = True
            i = end + 1
        elif char == '"':
            in_word = True
            i += 1
            while i < size and text[i] != '"':
                if text[i] == "\\" and i + 1 < size:
                    word.append(text[i + 1])
                    i += 2
                elif text.startswith("$(", i):
                    inner, i = read_substitution(text, i + 2)
                    script.nested.append(inner)
                    word.append("$SUBST")
                elif text[i] == "`":
                    end = text.find("`", i + 1)
                    end = size if end < 0 else end
                    script.nested.append(text[i + 1 : end])
                    word.append("$SUBST")
                    i = end + 1
                else:
                    word.append(text[i])
                    i += 1
            i += 1
        elif text.startswith("$(", i):
            inner, i = read_substitution(text, i + 2)
            script.nested.append(inner)
            word.append("$SUBST")
            in_word = True
        elif char == "`":
            end = text.find("`", i + 1)
            end = size if end < 0 else end
            script.nested.append(text[i + 1 : end])
            word.append("$SUBST")
            in_word = True
            i = end + 1
        elif text.startswith("<<", i) and not text.startswith("<<<", i):
            match = re.match(r"<<(-?)\s*(['\"]?)([\w.-]+)\2", text[i:])
            end_word()
            if match:
                heredocs.append((match.group(3), bool(words) and os.path.basename(words[0]) in SHELLS))
                i += match.end()
            else:
                i += 2
        elif char == "#" and not in_word:
            end = text.find("\n", i)
            i = size if end < 0 else end
        elif char == "\n":
            end_command()
            i += 1
            for delimiter, is_shell_input in heredocs:
                body: list[str] = []
                while i < size:
                    end = text.find("\n", i)
                    end = size if end < 0 else end
                    line = text[i:end]
                    i = end + 1
                    if line.strip() == delimiter:
                        break
                    body.append(line)
                if is_shell_input:
                    script.nested.append("\n".join(body))
            heredocs.clear()
        elif char in ";|&()":
            # 2>&1, &> 같은 리다이렉션의 &는 명령 구분자가 아니다.
            if char == "&" and ((i > 0 and text[i - 1] in "<>") or text[i + 1 : i + 2] == ">"):
                i += 1
                continue
            end_command()
            i += 1
        elif char in " \t\r":
            end_word()
            i += 1
        elif char in "<>":
            # `2>&1`의 2는 인자가 아니라 파일 디스크립터 번호다.
            if "".join(word).isdigit():
                word.clear()
                in_word = False
            end_word()
            words.append(char)
            i += 1
        else:
            word.append(char)
            in_word = True
            i += 1
    end_command()
    return script


def strip_redirections(words: list[str]) -> list[str]:
    result: list[str] = []
    skip = False
    for item in words:
        if item in "<>":
            skip = True
        elif skip:
            skip = False
        else:
            result.append(item)
    return result


def strip_prefixes(words: list[str]) -> list[str]:
    index = 0
    while index < len(words):
        item = words[index]
        if re.match(r"^[A-Za-z_]\w*=", item) or item in PREFIXES:
            index += 1
        elif item == "env":
            index += 1
            while index < len(words) and (words[index].startswith("-") or "=" in words[index]):
                index += 1
        elif item in {"timeout", "xargs", "nice"}:
            index += 1
            while index < len(words) and (words[index].startswith("-") or re.match(r"^\d", words[index])):
                index += 1
        else:
            break
    return words[index:]


class Guard:
    def __init__(self, project: str, cwd: str) -> None:
        self.project = os.path.realpath(project)
        self.cwd = os.path.realpath(cwd)

    def inside_project(self, path: str) -> bool:
        real = os.path.realpath(path)
        return real == self.project or real.startswith(self.project + os.sep)

    def current_branch(self) -> str | None:
        try:
            result = subprocess.run(
                ["git", "-C", self.project, "branch", "--show-current"],
                capture_output=True, text=True, timeout=5, check=False,
            )
        except (OSError, subprocess.SubprocessError):
            return None
        return result.stdout.strip() if result.returncode == 0 else None

    def check(self, text: str, depth: int = 0) -> Verdict | None:
        if depth > 5:
            return ask("중첩된 셸 명령이 너무 깊어 자동으로 검사할 수 없습니다.")
        script = parse(text)
        verdicts = [self.check(inner, depth + 1) for inner in script.nested]
        for raw in script.commands:
            words = strip_prefixes(strip_redirections(raw))
            if words:
                verdicts.append(self.check_command(words, depth))
        found = [item for item in verdicts if item]
        denied = [item for item in found if item.decision == "deny"]
        return (denied or found or [None])[0]

    def check_command(self, words: list[str], depth: int) -> Verdict | None:
        name = os.path.basename(words[0])
        if name == "cd":
            target = os.path.expanduser(words[1]) if len(words) > 1 else os.path.expanduser("~")
            if "$" not in target:
                self.cwd = os.path.realpath(os.path.join(self.cwd, target))
            return None
        if name in SHELLS:
            for index, item in enumerate(words[1:], 1):
                if re.match(r"^-[a-z]*c$", item) and index + 1 < len(words):
                    return self.check(words[index + 1], depth + 1)
            return None
        if name == "eval":
            return self.check(" ".join(words[1:]), depth + 1)
        if name == "git":
            return self.check_git(words[1:])
        if name == "gh":
            return check_gh(words[1:])
        if name == "hub" and "pull-request" in words:
            return deny("Pull Request 생성은 허용되지 않습니다.")
        return None

    def check_git(self, args: list[str]) -> Verdict | None:
        directory = self.cwd
        index = 0
        while index < len(args) and args[index].startswith("-"):
            option = args[index]
            if option in GIT_VALUE_OPTIONS:
                value = args[index + 1] if index + 1 < len(args) else ""
                if option == "-C":
                    directory = os.path.join(directory, os.path.expanduser(value))
                if option == "-c" and value.lower().startswith("alias."):
                    return deny("일회성 Git 별칭(-c alias.*)은 정책 검사를 우회하므로 허용되지 않습니다.")
                index += 1
            index += 1
        if index >= len(args) or not self.inside_project(directory):
            return None
        command, rest = args[index], args[index + 1 :]
        handler = getattr(self, "git_" + command.replace("-", "_"), None)
        return handler(rest) if handler else None

    # --- 브랜치와 워크트리 -------------------------------------------------

    def git_branch(self, rest: list[str]) -> Verdict | None:
        if has_flag(rest, "dDmMcCf", {"--delete", "--move", "--copy", "--force"}):
            return deny("브랜치 삭제, 이름 변경, 복사, 강제 이동은 허용되지 않습니다. main만 사용합니다.")
        reading = has_flag(rest, "lar", {
            "--list", "--all", "--remotes", "--contains", "--no-contains", "--merged", "--no-merged",
            "--points-at", "--show-current", "--sort", "--format", "--set-upstream-to", "--unset-upstream",
        }) or has_flag(rest, "u", set())
        if positionals(rest) and not reading:
            return deny("새 브랜치 생성은 허용되지 않습니다. 모든 작업은 main에서 진행합니다.")
        return None

    def git_switch(self, rest: list[str]) -> Verdict | None:
        if has_flag(rest, "cCd", {"--create", "--force-create", "--orphan", "--detach"}):
            return deny("브랜치 생성 또는 분리(detached HEAD) 전환은 허용되지 않습니다.")
        if has_flag(rest, "f", {"--force", "--discard-changes"}):
            return deny("작업 중인 변경을 버리는 전환은 허용되지 않습니다.")
        return self.move_to(positionals(rest))

    def git_checkout(self, rest: list[str]) -> Verdict | None:
        if has_flag(rest, "bBt", {"--orphan", "--detach", "--track"}):
            return deny("브랜치 생성 또는 분리(detached HEAD) 전환은 허용되지 않습니다.")
        if "--" in rest:
            return ask("파일의 커밋되지 않은 변경을 되돌리는 명령입니다. 사용자 변경이 사라지지 않는지 확인하세요.")
        if has_flag(rest, "f", {"--force"}):
            return deny("작업 중인 변경을 버리는 전환은 허용되지 않습니다.")
        names = positionals(rest)
        if names and names != [MAIN] and all(os.path.exists(os.path.join(self.cwd, name)) for name in names):
            return ask("파일의 커밋되지 않은 변경을 되돌리는 명령입니다. 사용자 변경이 사라지지 않는지 확인하세요.")
        return self.move_to(names)

    def move_to(self, names: list[str]) -> Verdict | None:
        if not names:
            return None
        if names != [MAIN]:
            return deny("main이 아닌 브랜치로 전환할 수 없습니다.")
        if self.current_branch() == MAIN:
            return None
        return ask("현재 브랜치가 main이 아닙니다. main으로 전환하려면 사용자 승인이 필요합니다.")

    def git_worktree(self, rest: list[str]) -> Verdict | None:
        if positionals(rest)[:1] == ["list"]:
            return None
        return deny("Git worktree 생성과 변경은 허용되지 않습니다.")

    # --- 기록과 작업 트리를 바꾸는 명령 --------------------------------------

    def git_commit(self, rest: list[str]) -> Verdict | None:
        if "--dry-run" in rest:
            return None
        if "--amend" in rest:
            return self.on_main() or ask("기존 커밋을 다시 쓰는 --amend입니다. 푸시한 커밋이면 사용하지 마세요.")
        return self.on_main() or ask("커밋은 사용자의 명시적 승인이 필요합니다.")

    def git_push(self, rest: list[str]) -> Verdict | None:
        if has_flag(rest, "f", {"--force", "--force-with-lease", "--force-if-includes", "--mirror"}):
            return deny("강제 푸시는 허용되지 않습니다.")
        if has_flag(rest, "d", {"--delete", "--prune"}):
            return deny("원격 브랜치 또는 태그 삭제는 허용되지 않습니다.")
        if has_flag(rest, "", {"--all", "--branches", "--tags"}):
            return deny("여러 ref를 한꺼번에 푸시할 수 없습니다. main만 푸시합니다.")
        for refspec in positionals(rest, {"-o", "--push-option", "--repo", "--receive-pack", "--exec"})[1:]:
            if refspec.startswith("+"):
                return deny("강제 refspec(+)은 허용되지 않습니다.")
            source, separator, destination = refspec.partition(":")
            if separator and not source:
                return deny("원격 브랜치 또는 태그 삭제는 허용되지 않습니다.")
            if (destination or source).removeprefix("refs/heads/") not in {MAIN, "HEAD"}:
                return deny("main 외의 ref로는 푸시할 수 없습니다.")
        return self.on_main() or ask("푸시는 사용자의 명시적 승인이 필요합니다.")

    def on_main(self) -> Verdict | None:
        branch = self.current_branch()
        if branch != MAIN:
            return deny(f"현재 브랜치가 main이 아닙니다(현재: {branch or '확인 불가'}). 기록을 바꾸는 명령을 실행할 수 없습니다.")
        return None

    def git_reset(self, rest: list[str]) -> Verdict | None:
        if has_flag(rest, "", {"--hard", "--merge", "--keep"}):
            return deny("작업 트리를 버릴 수 있는 git reset은 허용되지 않습니다.")
        head = rest[: rest.index("--")] if "--" in rest else rest
        if any(re.search(r"[~^]|@\{|^[0-9a-f]{7,40}$|^origin/", item) for item in positionals(head)):
            return ask("브랜치 포인터를 옮기는 git reset입니다. 사용자 승인이 필요합니다.")
        return None

    def git_clean(self, rest: list[str]) -> Verdict | None:
        if has_flag(rest, "n", {"--dry-run"}):
            return None
        return deny("추적되지 않는 파일을 삭제하는 git clean은 허용되지 않습니다. 미리보기는 -n을 사용하세요.")

    def git_stash(self, rest: list[str]) -> Verdict | None:
        if positionals(rest)[:1] in (["list"], ["show"]):
            return None
        return deny("사용자 변경을 숨기거나 버리는 git stash는 허용되지 않습니다.")

    def git_restore(self, rest: list[str]) -> Verdict | None:
        if has_flag(rest, "S", {"--staged"}) and not has_flag(rest, "W", {"--worktree"}):
            return None
        return ask("파일의 커밋되지 않은 변경을 되돌리는 명령입니다. 사용자 변경이 사라지지 않는지 확인하세요.")

    def git_rebase(self, rest: list[str]) -> Verdict | None:
        return deny("rebase는 허용되지 않습니다.")

    def git_merge(self, rest: list[str]) -> Verdict | None:
        if "--abort" in rest or positionals(rest) in (["origin/main"], ["FETCH_HEAD"]):
            return self.on_main() or ask("원격 main을 병합하는 명령입니다. 사용자 승인이 필요합니다.")
        return deny("다른 브랜치 병합은 허용되지 않습니다.")

    def git_pull(self, rest: list[str]) -> Verdict | None:
        if has_flag(rest, "r", set()) or any(item.startswith("--rebase") and item != "--rebase=false" for item in rest):
            return deny("rebase를 사용하는 pull은 허용되지 않습니다.")
        if any(item != MAIN for item in positionals(rest)[1:]):
            return deny("main 외의 브랜치는 가져와 병합할 수 없습니다.")
        return self.on_main()

    def git_fetch(self, rest: list[str]) -> Verdict | None:
        for refspec in positionals(rest)[1:]:
            _, separator, destination = refspec.partition(":")
            if separator and not destination.startswith("refs/remotes/"):
                return deny("로컬 브랜치를 만들거나 덮어쓰는 fetch refspec은 허용되지 않습니다.")
        return None

    def git_tag(self, rest: list[str]) -> Verdict | None:
        if has_flag(rest, "d", {"--delete"}):
            return deny("태그 삭제는 허용되지 않습니다.")
        if not positionals(rest) or has_flag(rest, "ln", {"--list", "--contains", "--points-at", "--merged"}):
            return None
        return ask("태그 생성은 사용자의 명시적 승인이 필요합니다.")

    def git_symbolic_ref(self, rest: list[str]) -> Verdict | None:
        if len(positionals(rest)) > 1 or has_flag(rest, "d", {"--delete"}):
            return deny("HEAD 등 symbolic ref 변경은 허용되지 않습니다.")
        return None

    def git_reflog(self, rest: list[str]) -> Verdict | None:
        if positionals(rest)[:1] in (["expire"], ["delete"]):
            return deny("reflog 삭제는 허용되지 않습니다.")
        return None

    def git_update_ref(self, rest: list[str]) -> Verdict | None:
        return deny("ref를 직접 변경하는 저수준 명령은 허용되지 않습니다.")

    git_filter_branch = git_update_ref
    git_filter_repo = git_update_ref


def check_gh(args: list[str]) -> Verdict | None:
    names = positionals(args, {"-R", "--repo", "-X", "--method", "-f", "-F", "-H", "--jq", "-q", "--input"})
    if names[:1] == ["pr"] and names[1:2] and names[1] in {"create", "merge", "checkout"}:
        return deny("Pull Request 생성, 병합, 체크아웃은 허용되지 않습니다.")
    if names[:1] == ["release"] and names[1:2] and names[1] in {"create", "delete", "edit", "upload"}:
        return deny("릴리스 게시와 변경은 자동으로 수행할 수 없습니다.")
    if names[:1] == ["api"] and len(names) > 1:
        writes = has_flag(args, "fF", {"--field", "--raw-field", "--input"}) or any(
            item.upper() in {"POST", "PUT", "PATCH", "DELETE"} for item in args
        )
        if writes and re.search(r"/(pulls|merges|releases|git/refs[^ ]*|branches/[^ ]*)/?$", names[1]):
            return deny("GitHub API를 통한 PR, 병합, 릴리스, ref 변경은 허용되지 않습니다.")
    return None


def has_flag(args: list[str], short: str, long: set[str]) -> bool:
    for item in args:
        if item == "--":
            return False
        if item.startswith("--"):
            if item.split("=", 1)[0] in long:
                return True
        elif item.startswith("-") and any(letter in item[1:] for letter in short):
            return True
    return False


def positionals(args: list[str], with_value: set[str] = frozenset()) -> list[str]:
    result, skip = [], False
    for item in args:
        if skip:
            skip = False
        elif item in with_value:
            skip = True
        elif item != "--" and not (item.startswith("-") and len(item) > 1):
            result.append(item)
    return result


def main() -> int:
    try:
        payload = json.load(sys.stdin)
        command = payload.get("tool_input", {}).get("command", "")
        project = os.environ.get("CLAUDE_PROJECT_DIR") or payload.get("cwd") or os.getcwd()
        cwd = payload.get("cwd") or project
    except (json.JSONDecodeError, AttributeError) as error:
        print(f"[git-guard] 훅 입력을 해석할 수 없습니다: {error}", file=sys.stderr)
        return 2
    if not isinstance(command, str) or not re.search(r"\b(git|gh|hub)\b", command):
        return 0
    verdict = Guard(project, cwd).check(command)
    if verdict:
        json.dump({
            "hookSpecificOutput": {
                "hookEventName": "PreToolUse",
                "permissionDecision": verdict.decision,
                "permissionDecisionReason": verdict.reason,
            }
        }, sys.stdout, ensure_ascii=False)
    return 0


if __name__ == "__main__":
    sys.exit(main())
