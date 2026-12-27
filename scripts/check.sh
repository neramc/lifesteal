#!/usr/bin/env bash
# 커밋 전 전체 검증: 포맷, 훅 테스트, 컴파일, 단위·SQLite 테스트, JAR 빌드와 내용 검사.
set -euo pipefail
cd "$(dirname "${BASH_SOURCE[0]}")/.."

branch="$(git branch --show-current)"
if [[ "$branch" != "main" ]]; then
  echo "경고: 현재 브랜치가 main이 아닙니다: ${branch:-분리된 HEAD}" >&2
fi

git diff --check
python3 scripts/claude/test_hooks.py
./gradlew spotlessCheck check shadowJar "$@"
scripts/verify-jar.sh
