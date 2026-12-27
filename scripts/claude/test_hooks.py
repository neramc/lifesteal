#!/usr/bin/env python3
"""Claude Code 훅 테스트. 실행: python3 scripts/claude/test_hooks.py"""

from __future__ import annotations

import json
import os
import subprocess
import sys
import tempfile
import unittest

HERE = os.path.dirname(os.path.abspath(__file__))

DENY = [
    "git branch feature",
    "git branch -D old",
    "git branch -m main trunk",
    "git checkout -b feature",
    "git checkout feature",
    "git switch -c feature",
    "git switch develop",
    "git switch --detach HEAD~1",
    "git worktree add ../copy",
    "git push --force origin main",
    "git push -f",
    "git push --force-with-lease origin main",
    "git push origin +main",
    "git push origin :main",
    "git push origin main:feature",
    "git push origin feature",
    "git push --tags",
    "git reset --hard",
    "git reset --hard origin/main",
    "git clean -fd",
    "git stash",
    "git stash pop",
    "git rebase origin/main",
    "git merge feature",
    "git pull --rebase",
    "git fetch origin feature:feature",
    "git update-ref refs/heads/x HEAD",
    "git -c alias.x='reset --hard' x",
    "gh pr create --title x",
    "gh release create v1",
    "gh api repos/o/r/pulls -f title=x",
    "gh api -X POST repos/o/r/git/refs -f ref=refs/heads/x",
    "echo ok && git reset --hard",
    "FOO=1 git push -f",
    "bash -c 'git reset --hard'",
    'echo "$(git clean -fdx)"',
    "bash <<'EOF'\ngit reset --hard\nEOF",
    "git status; sudo git checkout -b x",
    "cd src && git clean -f",
    "git status 2>&1 | cat; git branch x",
    "git push origin feature 2>&1",
]

ASK = [
    "git commit -m 'feat: x'",
    "git commit --amend",
    "git push",
    "git push -u origin main",
    "git push origin HEAD",
    "git push origin HEAD:main",
    "git push -u origin main 2>&1 | tail -3",
    "git push origin main > push.txt 2>/dev/null",
    "git restore src/A.java",
    "git checkout -- src/A.java",
    "git reset --soft HEAD~1",
    "git tag v1.0.0",
    "git merge --ff-only origin/main",
    "git add -A && git commit -m \"$(cat <<'EOF'\nfix: git reset --hard 설명\nEOF\n)\"",
]

PASS = [
    "git status --short --branch",
    "git branch --show-current",
    "git branch -a -vv",
    "git branch --list 'x*'",
    "git branch --contains HEAD",
    "git log --oneline -20 --all",
    "git diff --check",
    "git switch main",
    "git checkout main",
    "git worktree list",
    "git stash list",
    "git clean -nd",
    "git reset HEAD src/A.java",
    "git restore --staged src/A.java",
    "git fetch origin main",
    "git tag --list",
    "git branch 2>/dev/null",
    "git add -A",
    "git push-notes-is-not-a-command",
    "grep -rn 'git push --force' docs",
    "echo 'git reset --hard'",
    "cat <<'EOF' > note.md\ngit reset --hard\nEOF",
    "gh api repos/o/r/pulls",
    "gh run list",
    "./gradlew check",
    "git -C /tmp checkout -b elsewhere",
    "cd /tmp && git reset --hard",
]


class HookTestCase(unittest.TestCase):
    def setUp(self) -> None:
        self.directory = tempfile.TemporaryDirectory()
        self.repo = os.path.join(os.path.realpath(self.directory.name), "repo")
        os.makedirs(os.path.join(self.repo, "src"))
        self.git("init", "-q", "-b", "main")
        self.write("src/A.java", "class A {}\n")
        self.git("add", "-A")
        self.git("-c", "user.name=t", "-c", "user.email=t@example.invalid", "commit", "-qm", "init")

    def tearDown(self) -> None:
        self.directory.cleanup()

    def git(self, *args: str) -> None:
        subprocess.run(["git", "-C", self.repo, *args], check=True, capture_output=True)

    def write(self, name: str, content: str) -> str:
        path = os.path.join(self.repo, name)
        with open(path, "w", encoding="utf-8") as handle:
            handle.write(content)
        return path

    def run_hook(self, script: list[str], tool_input: dict) -> subprocess.CompletedProcess:
        payload = {"tool_name": "Bash", "cwd": self.repo, "tool_input": tool_input}
        return subprocess.run(
            script, input=json.dumps(payload), text=True, capture_output=True, check=False,
            env={**os.environ, "CLAUDE_PROJECT_DIR": self.repo},
        )

    def decision(self, command: str) -> str:
        result = self.run_hook([sys.executable, os.path.join(HERE, "git_guard.py")], {"command": command})
        self.assertEqual(0, result.returncode, result.stderr)
        if not result.stdout:
            return "pass"
        return json.loads(result.stdout)["hookSpecificOutput"]["permissionDecision"]

    def check_file(self, path: str) -> subprocess.CompletedProcess:
        return self.run_hook(["bash", os.path.join(HERE, "check-diff.sh")], {"file_path": path})


class GitGuardTest(HookTestCase):
    def test_decisions_on_main(self) -> None:
        for expected, commands in (("deny", DENY), ("ask", ASK), ("pass", PASS)):
            for command in commands:
                with self.subTest(expected=expected, command=command):
                    self.assertEqual(expected, self.decision(command))

    def test_history_changes_are_denied_off_main(self) -> None:
        self.git("switch", "-qc", "other")
        self.assertEqual("deny", self.decision("git commit -m x"))
        self.assertEqual("deny", self.decision("git push origin main"))
        self.assertEqual("ask", self.decision("git switch main"))
        self.assertEqual("pass", self.decision("git status"))

    def test_malformed_input_blocks(self) -> None:
        result = subprocess.run(
            [sys.executable, os.path.join(HERE, "git_guard.py")], input="{", text=True, capture_output=True, check=False,
        )
        self.assertEqual(2, result.returncode)


class CheckDiffTest(HookTestCase):
    def test_clean_file_passes(self) -> None:
        self.assertEqual(0, self.check_file(self.write("src/B.java", "class B {}\n")).returncode)

    def test_trailing_whitespace_is_reported(self) -> None:
        result = self.check_file(self.write("src/B.java", "class B {} \n"))
        self.assertEqual(2, result.returncode)
        self.assertIn("trailing whitespace", result.stderr)

    def test_conflict_marker_is_reported(self) -> None:
        result = self.check_file(self.write("src/B.java", "<<<<<<< HEAD\nclass B {}\n=======\n>>>>>>> x\n"))
        self.assertEqual(2, result.returncode)

    def test_file_outside_project_is_ignored(self) -> None:
        outside = os.path.join(self.directory.name, "outside.txt")
        with open(outside, "w", encoding="utf-8") as handle:
            handle.write("x \n")
        self.assertEqual(0, self.check_file(outside).returncode)


if __name__ == "__main__":
    unittest.main()
